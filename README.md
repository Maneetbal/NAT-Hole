# NAT-Hole

[![Build](https://github.com/Maneetbal/NAT-Hole/actions/workflows/build.yml/badge.svg)](https://github.com/Maneetbal/NAT-Hole/actions/workflows/build.yml)

A Java library for gateway discovery and router port mapping using **UPnP IGD**, **NAT-PMP**, and **PCP**.

## Features

- Java 8-compatible source and bytecode.
- Discovers UPnP IGD devices through SSDP on active IPv4 network interfaces.
- Probes default gateways for PCP and NAT-PMP support.
- Enumerates multiple network interfaces/default routes where the operating system exposes them.
- TCP and UDP mappings with configurable ports, lease duration, and description.
- No third-party runtime dependencies.
- Port-mapping removal API; datagram-based results retain the gateway that created the mapping.

## Requirements

- Java 8 or newer.
- Maven 3.8+ to build from source.
- Permission to communicate with local network devices.

## Gateway discovery

Discovery is separate from mapping: calling `discoverGateways()` only sends protocol discovery requests. It does not open a port.

```java
NatHoleClient client = NatHoleClient.builder()
    .timeoutMillis(3000)
    .build();

for (GatewayInfo gateway : client.discoverGateways()) {
    System.out.println("Gateway: " + gateway.getGatewayAddress());
    System.out.println("Interface: " + gateway.getInterfaceName());
    System.out.println("Local address: " + gateway.getLocalAddress());
    System.out.println("Protocols: " + gateway.getSupportedProtocols());
}
```

UPnP discovery sends SSDP M-SEARCH requests per usable IPv4 interface, validates the response headers, then parses the device description to find a WANIPConnection or WANPPPConnection service. PCP and NAT-PMP are probed at default gateways obtained from the host routing table. Their support is not inferred from UPnP responses because they are separate protocols.

## Quick start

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

`map(request)` tries UPnP first, then PCP and NAT-PMP on gateways that answered discovery. NAT-PMP is IPv4-only. PCP supports IPv4 and IPv6 addressing.

For hosts where the default route is not the gateway you want to use, specify it explicitly:

```java
NatHoleClient client = NatHoleClient.builder()
    .gatewayAddress("192.168.1.1")
    .timeoutMillis(3000)
    .build();

PortMappingResult mapping = client.mapWithProtocol(request, MappingProtocol.NAT_PMP);
```

The default-route resolver uses the operating system's route information (Linux `ip route` with `/proc/net/route` fallback, Windows `route PRINT -4`, and macOS `route -n get`). For unusual VPN, multi-WAN, or restricted environments, set `gatewayAddress` explicitly.

## Build

```bash
git clone https://github.com/Maneetbal/NAT-Hole.git
cd NAT-Hole
mvn clean verify
```

The JAR is generated at `target/nat-hole-0.1.0.jar`.

## Build automation

Every push and pull request runs `mvn clean verify` on the configured Java-version matrix. When all tests pass, a separate job builds the JAR and uploads it as a GitHub Actions artifact for 14 days. The workflow can also be started manually from the Actions tab.

## Networking caveats

- A mapping request can be rejected by the router.
- A discovery timeout means that no valid response was received; it does not prove that a protocol is unsupported. Firewalls, VLAN isolation, Wi-Fi client isolation, VPNs, and router configuration can prevent discovery.
- CGNAT, double NAT, ISP filtering, and upstream firewalls can prevent inbound internet access even when the local router accepts a mapping.
- A successful mapping is not proof of public reachability.
- NAT-Hole does not configure the host-operating-system firewall, DNS, or router WAN settings.
- UPnP should only be enabled on trusted networks. Request only necessary ports and lease durations.
- Run network operations asynchronously in latency-sensitive applications.

## License

Apache License 2.0. See [LICENSE](LICENSE).
