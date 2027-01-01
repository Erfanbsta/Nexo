# MasterDnsVPN support

[MasterDnsVPN](https://github.com/masterking32/MasterDnsVPN) is a DNS tunnel, not an Xray protocol. Nexo runs the official upstream Go client as a companion process and routes app TCP traffic through its loopback SOCKS5 listener.

```
apps -> Android TUN -> Xray -> authenticated SOCKS5 (127.0.0.1) -> MasterDnsVPN client -> DNS resolvers -> authoritative tunnel server
```

## What Nexo supports

- One Android `VpnService`, one TUN and the existing Xray runtime remain the only app VPN path.
- The companion client is the official upstream Termux executable, pinned to `v2026.11.18.210322-7198b45` and verified by SHA-256 at build time.
- The upstream UDP resolver sockets are passed to Nexo through `FD_CONTROL_UNIX_SOCKET`; Nexo calls `VpnService.protect(fd)` before those sockets connect, preventing DNS tunnel recursion into the VPN.
- The local SOCKS listener binds to loopback with random per-session credentials.
- `masterdns://` links can be added from clipboard, QR/share intents and supported text subscriptions; manual creation and structured editing are available.
- Resolvers support numeric IP addresses, IP:port, CIDR ranges and CIDR:port, including comment lines in the resolver list. CIDR expansion is capped at 4,096 addresses per profile to prevent oversized resolver lists.
- Encryption methods 0–5 are accepted; method 0 does not require a key.
- Resolver selection uses upstream strategy 9, with upstream sample duplication defaults. The per-profile ranked resolver cache is retained between connections in Android's no-backup private storage to make subsequent FastStart sessions faster. MTU scan parallelism is capped at 8 on Android to reduce burst load. MTU scan parallelism is capped at 8 on Android to reduce burst load. The per-profile ranked resolver cache is retained between connections in Android's no-backup private storage to make subsequent FastStart sessions faster.
- Nexo waits for the upstream session-initialized signal and then requires an authenticated HTTPS packet-path probe before showing Connected.
- During an active session, Nexo rechecks the authenticated packet path every 60 seconds with a longer deadline; process liveness alone is not considered sufficient.

## Traffic and DNS behavior

- The upstream transport carries TCP streams over DNS. Nexo blocks non-DNS UDP in the Xray routing layer; apps that support TCP fallback can fall back from QUIC, but UDP-only apps will not work through this profile.
- Nexo's Xray DNS policy remains in control. The built-in MasterDnsVPN local DNS listener/cache is disabled in this integration; the configured Nexo DNS resolver is used over TCP through the tunnel.
- This is a fallback transport for restrictive networks, not a replacement for normal VLESS/VMess/Trojan/Hysteria2 transports. DNS tunneling is inherently slower and depends on resolver reachability, domain delegation, server key and server-side encryption method.

## Platform and binary

`prepareMasterDnsBinaries` downloads the official release and verifies the exact SHA-256 for `arm64-v8a` and `armeabi-v7a`. There is no upstream x86 or x86_64 client executable, so MasterDNS profiles cannot connect on those ABIs. Other Nexo protocols continue to use the supported Xray ABIs.

Temporary client TOML (which contains the shared key) and resolver files are stored under Android's no-backup app-private directory and removed when the session closes.

## Known limitations (not parity claims)

- MasterDNS profiles are not included in the existing Xray batch-ping API; the Home ping action does not measure their DNS-tunnel latency.
- Nexo does not yet expose the upstream per-resolver live statistics dashboard or MTU scan progress. Only selected lifecycle messages are written to Diagnostics.
- Advanced upstream client knobs (compression, base-encoded payloads, worker/ARQ tuning, local DNS cache, runtime stats and custom MTU tuning) remain at the pinned client's defaults or Nexo's conservative fixed mobile values; they are not yet exposed in the profile editor.
- DNS-over-HTTPS, DNS-over-TLS, `auto` resolver pools, Hiddify `dnst://` links and `whitedns.profile` links are not supported by this direct upstream-client integration.
- The integration has not been verified on a physical device or against a live MasterDnsVPN server. A passing build/unit suite cannot replace that test.

## Upstream references

- [MasterDnsVPN project and setup guide](https://github.com/masterking32/MasterDnsVPN)
- [Upstream client configuration reference](https://github.com/masterking32/MasterDnsVPN/blob/main/client_config.toml.simple)
- [Hiddify's MasterDNS interoperability notes](https://github.com/hiddify/hiddify.com/blob/main/docs/core/features/protocols/masterdns.md)
