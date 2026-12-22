# NAT-Hole

[![Build](https://github.com/Maneetbal/NAT-Hole/actions/workflows/build.yml/badge.svg)](https://github.com/Maneetbal/NAT-Hole/actions/workflows/build.yml)

A lightweight, standalone Java library for router port mapping with **UPnP IGD**, **NAT-PMP**, and **PCP**. It is not Minecraft-specific and has no Bukkit, Spigot, or Paper dependency.

## Features

- Java 8 source/bytecode compatibility; CI tests Java 8, 11, 17, 21, 25, and 27.
- UPnP IGD discovery through SSDP and SOAP mapping.
- NAT-PMP and PCP mappings when the gateway address is configured.
- TCP and UDP port mappings, configurable lease, external port, and description.
- No third-party runtime dependencies.
- Mapping removal API.
- Suitable for ordinary Java applications and Minecraft plugin integrations.

## Requirements

- Java 8 or newer.
- Maven 3.8+ to build from source.
- Permission to communicate with local network devices.

## Build

```bash
git clone https://github.com/Maneetbal/NAT-Hole.git
cd NAT-Hole
mvn clean verify
```

The JAR is generated at `target/nat-hole-0.1.0.jar`.

## Quick start

UPnP discovery is automatic:

```java
NatHoleClient client = NatHoleClient.builder().timeoutMillis(3000).build();

PortMappingRequest request = PortMappingRequest.builder()
    .internalPort(25565)
    .externalPort(25565)
    .protocol(TransportProtocol.TCP)
    .description("Java server")
    .lifetimeSeconds(3600)
    .build();

PortMappingResult mapping = client.map(request);
System.out.println(mapping.getProtocol() + " mapped port " + mapping.getExternalPort());

// On shutdown:
client.unmap(request, mapping);
```

For PCP or NAT-PMP, specify your router's LAN address:

```java
NatHoleClient client = NatHoleClient.builder()
    .gatewayAddress("192.168.1.1")
    .timeoutMillis(3000)
    .build();
PortMappingResult mapping = client.mapWithProtocol(request, MappingProtocol.PCP);
```

`map(request)` tries UPnP first, then PCP and NAT-PMP if a gateway address was supplied. Use `mapWithProtocol` to select a protocol explicitly.

## Minecraft plugin integration

NAT-Hole is a normal Java dependency; it does not implement a plugin entry point or bundle Minecraft APIs. See [docs/minecraft.md](docs/minecraft.md) for dependency configuration, shading, and asynchronous lifecycle usage.

## Build automation

Every push and pull request runs `mvn clean verify` on Java 8, 11, 17, 21, 25, and 27. When all tests pass, a separate job builds the JAR and uploads it as a GitHub Actions artifact for 14 days. The workflow can also be started manually from the Actions tab.

The project targets Java 8 APIs and bytecode. CI tests through Java 27; newer JVMs should remain compatible but are not claimed as tested until added to the matrix.

## Networking caveats

- A mapping request can be rejected by the router.
- CGNAT, double NAT, ISP filtering, and upstream firewalls can prevent inbound internet access even when the local router accepts a mapping.
- A successful mapping is not proof of public reachability.
- NAT-PMP is IPv4-only. PCP supports IPv4 and IPv6 addressing.
- NAT-Hole does not configure the host operating-system firewall, DNS, or router WAN settings.
- UPnP should only be enabled on trusted networks. Request only necessary ports and lease durations.
- Run network operations asynchronously in latency-sensitive applications.

## License

Apache License 2.0. See [LICENSE](LICENSE).
