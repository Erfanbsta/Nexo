# Native Custom Routing Policy

**Status:** implemented in the Native session config path; pinned-runtime config-test and device acceptance are still required.

## Syntax

Enter one rule per line:

```text
domain:example.com => direct
ip:192.0.2.10 => proxy
cidr:10.0.0.0/8 => block
geoip:private => block
geosite:category-ads => block
full:login.example.com => proxy
```

Blank lines and lines beginning with `#` are ignored. Matchers and actions are case-insensitive. Inline comments, arbitrary regular expressions, wildcards and unknown matcher types are not supported.

## Matchers

| Matcher | Xray mapping | Meaning |
|---|---|---|
| `domain:name` | `domain:...` | Domain suffix match |
| `full:name` | `full:...` | Exact domain match |
| `ip:address` | `address/32` or `address/128` | Exact numeric IP match |
| `cidr:network/prefix` | `ip` CIDR | Numeric IPv4/IPv6 network |
| `geoip:name` | `geoip:...` in `ip` | Runtime GeoIP list |
| `geosite:name` | `geosite:...` in `domain` | Runtime GeoSite list |

IP/CIDR inputs must be numeric literals; hostnames are not resolved by the rule parser. GeoIP/GeoSite list names must exist in the bundled Xray geodata or the pinned runtime's config validation will reject the session.

## Actions

- `proxy`: send matching traffic through the selected profile's default proxy outbound.
- `direct`: send matching traffic through a Xray `freedom` outbound. A compatible existing `direct` outbound is reused when unambiguous; otherwise a dedicated one is added.
- `block`: send matching traffic to a Xray `blackhole` outbound. A compatible existing `block` outbound is reused when unambiguous; otherwise a dedicated one is added.

Direct is an explicit user choice and intentionally bypasses the selected proxy for matching traffic.

## Evaluation order and scope

1. Nexo's virtual-system-DNS interception rule remains first and is not overridden by custom routing.
2. Custom Native rules run in the order entered and apply only to Nexo's generated native TUN ingress for TUN traffic.
3. Imported profile routing rules run afterward in their original order and remain unchanged.
4. Nexo's default proxy fallback for the generated native TUN ingress runs last.

This gives explicit user rules precedence for VPN traffic without changing other imported profile inbounds or deleting profile rules.

## Validation and limits

- Maximum 64 KiB UTF-8 for the whole editor value.
- Maximum 256 non-comment rules.
- Maximum 1,024 characters per rule.
- Duplicate matchers are rejected.
- Unsupported actions, malformed domains, non-numeric IPs, invalid CIDRs and invalid GeoIP/GeoSite names are rejected before profile resolution and runtime startup.
- The settings screen validates before saving; session preparation validates again so corrupted or migrated preferences fail closed.

## Acceptance still required

JVM tests cover parsing, validation, order, scope and generated outbound selection. Before production claims, validate the assembled JSON with the exact pinned Xray binary and test real traffic for domain/IP/CIDR/GeoIP/GeoSite matches, all three actions, IPv4/IPv6, interaction with imported profile rules, DNS behavior and leak behavior on physical devices.

## One-tap presets

The Network screen switches are ordinary lines in the custom rules, so they can be read and edited there.

| Switch | Lines |
| --- | --- |
| Bypass local network | `geoip:private => direct` |
| Bypass Iran sites | `domain:ir => direct`, `geoip:ir => direct` |
| Block ads | `geosite:category-ads-all => block` (kept above the bypass rules) |

The Iran preset covers `.ir` domains and Iranian IP destinations. It is not a complete list of Iranian sites: services on other domains are only matched when the request targets an IP address.
