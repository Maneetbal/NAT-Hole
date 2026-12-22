# NMPF Library

[![Build](https://github.com/that1tg/nmpf-lib/actions/workflows/build.yml/badge.svg)](https://github.com/that1tg/nmpf-lib/actions/workflows/build.yml)

The networking library used by [NMPF](https://github.com/that1tg/nmpf), the main **No More Port Forwarding** application. It provides NMPF with automatic gateway discovery and port mapping through **UPnP IGD**, **NAT-PMP**, and **PCP**.\n\nA lightweight, dependency-free Java library designed to be reusable by other Java applications.

## Features

- Java 8-compatible source and bytecode.
- Concurrent UPnP IGD discovery through SSDP.
- PCP and NAT-PMP detection through operating-system default routes.
- TCP and UDP mappings with configurable ports, lease duration, and descriptions.
- Gateway information, external-address lookup, and mapping removal.
- No third-party runtime dependencies.

## Quick start

```java
import io.github.that1tg.nmpflib.*;

NmpfClient client = NmpfClient.builder()
    .timeoutMillis(3000)
    .build();

for (GatewayInfo gateway : client.discoverGateways()) {
    System.out.println(gateway.getGatewayAddress());
    System.out.println(gateway.getSupportedProtocols());
}

PortMappingRequest request = PortMappingRequest.builder()
    .internalPort(25565)
    .externalPort(25565)
    .protocol(TransportProtocol.TCP)
    .description("NMPF")
    .lifetimeSeconds(3600)
    .build();

PortMappingResult mapping = client.map(request);
client.unmap(request, mapping);
```

`map()` tries UPnP IGD, PCP, then NAT-PMP. Use `mapWithProtocol()` to select a protocol explicitly. An optional gateway can be supplied with `gatewayAddress()`; otherwise, the library discovers gateways from the system's network routes and interfaces.

## Build from source

Requires JDK 8 or newer and Maven.

```bash
git clone https://github.com/that1tg/nmpf-lib.git
cd nmpf-lib
mvn clean verify
```

The JAR is generated at `target/nmpf-lib-0.1.0.jar`.

To use the library from another local Maven project, first run `mvn install`, then add:

```xml
<dependency>
  <groupId>io.github.that1tg</groupId>
  <artifactId>nmpf-lib</artifactId>
  <version>0.1.0</version>
</dependency>
```

These are Maven coordinates for local installation; this does not imply that the artifact is published to a public repository.

## Notes

- NAT-PMP is IPv4-only; PCP supports IPv4 and IPv6 addressing.
- A discovery timeout means no valid response was received; it does not prove a protocol is unsupported.
- VPNs, VLANs, client isolation, firewalls, CGNAT, double NAT, and ISP filtering can affect discovery or public reachability.
- A successful mapping does not guarantee that the port is reachable from the internet.
- The library does not change host firewalls, DNS, or router WAN configuration.
- Run discovery, mapping, and unmapping away from latency-sensitive threads.

## License

Apache License 2.0. See [LICENSE](LICENSE).
