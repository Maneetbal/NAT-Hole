# NAT-Hole

[![Build](https://github.com/Maneetbal/NAT-Hole/actions/workflows/build.yml/badge.svg)](https://github.com/Maneetbal/NAT-Hole/actions/workflows/build.yml)

A Java library for router port mapping using **UPnP IGD**, **NAT-PMP**, and **PCP**.

## Features

- Java 8-compatible source and bytecode.
- UPnP IGD discovery through SSDP and SOAP.
- NAT-PMP and PCP mappings when the gateway address is configured.
- TCP and UDP mappings with configurable ports, lease duration, and description.
- No third-party runtime dependencies.
- Port-mapping removal API.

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

// Remove the mapping when it is no longer needed:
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

## Build automation

Every push and pull request runs `mvn clean verify` on the configured Java-version matrix. When all tests pass, a separate job builds the JAR and uploads it as a GitHub Actions artifact for 14 days. The workflow can also be started manually from the Actions tab.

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
