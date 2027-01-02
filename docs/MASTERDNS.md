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
- Resolvers support numeric IP addresses, IP:port, CIDR ranges and CIDR:port, including comment lines. Each profile accepts up to 1,024 resolver entries; CIDR expansion and total domain/resolver MTU-probe targets are independently capped at 1,024 to keep startup work bounded.
- Manual creation and editing expose upload/download MTU bounds, retry count, timeout, parallelism and Base64 DNS-answer encoding. Android MTU parallelism is capped at 16; values are saved in the share link and passed to the upstream client. Packet duplication follows upstream limits (1–10 for normal packets and 1–12 for setup packets).
- Encryption methods 0–5 are accepted; method 0 does not require a key.
- Resolver selection defaults to upstream strategy 3; packet duplication and setup duplication are profile-configurable. LZ4 compression (type 2) is enabled in both directions. Android keeps MTU discovery parallelism capped at 16; the SOCKS endpoint, credentials and DNS behavior remain app-managed. The per-profile ranked resolver cache is retained between connections in Android's no-backup private storage to make subsequent FastStart sessions faster. MTU scan parallelism is capped at 16 on Android to bound device load.
- Nexo waits for the upstream session-initialized signal and then requires an authenticated HTTPS packet-path probe before showing Connected.
- During an active session, Nexo rechecks the authenticated packet path every 60 seconds with a longer deadline; process liveness alone is not considered sufficient.

## Traffic and DNS behavior

- The upstream transport carries TCP streams over DNS. Nexo blocks non-DNS UDP in the Xray routing layer; apps that support TCP fallback can fall back from QUIC, but UDP-only apps will not work through this profile.
- Nexo's Xray DNS policy remains in control. The built-in MasterDnsVPN local DNS listener/cache is disabled in this integration; the configured Nexo DNS resolver is used over TCP through the tunnel.
- This is a fallback transport for restrictive networks, not a replacement for normal VLESS/VMess/Trojan/Hysteria2 transports. DNS tunneling is inherently slower and depends on resolver reachability, domain delegation, server key and server-side encryption method.

## Platform and binary

`prepareMasterDnsBinaries` downloads the official release and verifies the exact SHA-256 for `arm64-v8a` and `armeabi-v7a`. There is no upstream x86 or x86_64 client executable, so MasterDNS profiles cannot connect on those ABIs. Other Nexo protocols continue to use the supported Xray ABIs.

Temporary client TOML (which contains the shared key) is stored under Android's no-backup app-private directory and deleted after session initialization; the per-profile ranked resolver cache is retained there between connections.

## Known limitations (not parity claims)

- Home ping now measures DNS response round-trip time for up to eight evenly sampled MasterDNS resolver endpoints. This is a resolver reachability/latency signal, not a measurement of authenticated end-to-end tunnel latency.
- Nexo does not yet expose the upstream per-resolver live statistics dashboard. Diagnostics records MTU scan start/completion and a privacy-safe valid/rejected/total resolver summary; raw resolver/domain rows are not copied into diagnostics.
- Compression and selected worker/queue/session-retry values use fixed mobile-safe defaults rather than profile-editor controls. Worker/ARQ tuning, local DNS cache and live runtime statistics are not yet exposed in the profile editor.
- DNS-over-HTTPS, DNS-over-TLS, `auto` resolver pools and Hiddify `dnst://` links are not supported by this direct upstream-client integration. WhiteDNS `whitedns.profile` MasterDNS links are accepted and retain their schema when edited.
- Proxy Only can run the MasterDNS companion and Xray SOCKS outbound without creating a TUN; apps must still be configured to use the local `127.0.0.1` SOCKS endpoint.
- The integration has not been verified on a physical device or against a live MasterDnsVPN server. A passing build/unit suite cannot replace that test.

## Upstream references

- [MasterDnsVPN project and setup guide](https://github.com/masterking32/MasterDnsVPN)
- [Upstream client configuration reference](https://github.com/masterking32/MasterDnsVPN/blob/main/client_config.toml.simple)
- [Hiddify's MasterDNS interoperability notes](https://github.com/hiddify/hiddify.com/blob/main/docs/core/features/protocols/masterdns.md)
