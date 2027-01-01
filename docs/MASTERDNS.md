# MasterDnsVPN support

[MasterDnsVPN](https://github.com/masterking32/MasterDnsVPN) is a DNS tunnel. It is not part of Xray, so Nexo runs the official client executable beside Xray.

```
apps -> Android TUN -> Xray -> SOCKS5 on 127.0.0.1 -> MasterDnsVPN client -> DNS resolvers -> your server
```

- One `VpnService` and one TUN, as for every other config.
- The client's sockets are protected with `VpnService.protect` through its `FD_CONTROL_UNIX_SOCKET` option.
- The local SOCKS port and its credentials are random for each connection.
- Only TCP and DNS are carried. Other UDP is blocked, so apps fall back from QUIC to TCP.
- DNS defaults to `tcp://1.1.1.1` through the tunnel; a DNS choice in Settings replaces it.

## Adding a config

Use **Import manually → MasterDNS**, or import a `masterdns://` link (clipboard, QR code, share, subscription).
The encryption method and key must match the server.

## Binary

`prepareMasterDnsBinaries` downloads release `v2026.11.18.210322-7198b45` and verifies the SHA-256 of each executable (`arm64-v8a`, `armeabi-v7a`). Upstream publishes no x86 build.

## Limits

- Not verified on a device yet.
- MasterDNS configs are skipped by the ping test.
- While connected, the periodic health check only confirms that the client process is alive.
- Startup can take over a minute with many resolvers; Nexo gives up after 75 seconds.
