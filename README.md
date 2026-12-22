# iUPnP

[![Build](https://github.com/Maneetbal/iupnp/actions/workflows/build.yml/badge.svg)](https://github.com/Maneetbal/iupnp/actions/workflows/build.yml)

A dependency-free Java library for gateway discovery and port mapping with **UPnP IGD**, **NAT-PMP**, and **PCP**.

## Features

- Java 8-compatible source and bytecode.
- Multi-interface UPnP IGD discovery through SSDP.
- Automatic PCP and NAT-PMP detection through system default routes.
- TCP/UDP mappings, configurable ports, lease duration, and description.
- Gateway details and mapping removal support.
- No third-party runtime dependencies.

## Discover gateways

Discovery only probes protocol support; it does not create mappings.

```java
IupnpClient client = IupnpClient.builder().timeoutMillis(3000).build();

for (GatewayInfo gateway : client.discoverGateways()) {
    System.out.println(gateway.getGatewayAddress());
    System.out.println(gateway.getInterfaceName());
    System.out.println(gateway.getSupportedProtocols());
}
```

## Create and remove a mapping

```java
PortMappingRequest request = PortMappingRequest.builder()
    .internalPort(25565)
    .externalPort(25565)
    .protocol(TransportProtocol.TCP)
    .description("Minecraft server")
    .lifetimeSeconds(3600)
    .build();

PortMappingResult mapping = client.map(request);
client.unmap(request, mapping);
```

`map()` tries UPnP IGD, PCP, then NAT-PMP. Use `mapWithProtocol()` to select a protocol explicitly. For PCP/NAT-PMP, an optional gateway address can be supplied with `gatewayAddress()`. Otherwise, iUPnP checks the operating system's default routes.

## Build

```bash
git clone https://github.com/Maneetbal/iupnp.git
cd iupnp
mvn clean verify
```

The JAR is generated at `target/iupnp-0.1.0.jar`.

## Notes

- NAT-PMP is IPv4-only; PCP supports IPv4 and IPv6 addressing.
- A discovery timeout means no valid response was received; it does not prove a protocol is unsupported.
- VPNs, VLANs, client isolation, firewalls, CGNAT, double NAT, and ISP filtering can affect discovery or public reachability.
- A successful mapping does not guarantee that the port is reachable from the internet.
- iUPnP does not change host firewalls, DNS, or router WAN configuration.
- Run discovery, mapping, and unmapping away from latency-sensitive threads.

## License

Apache License 2.0. See [LICENSE](LICENSE).
