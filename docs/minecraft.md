# Minecraft Java plugin integration

NAT-Hole is a standalone Java library. It has no Bukkit, Spigot, Paper, or Minecraft dependency, so it can also be used by command-line tools, desktop applications, and server software.

## Maven

Build and install NAT-Hole locally:

```bash
mvn install
```

Add this to your plugin project's `pom.xml`:

```xml
<dependency>
  <groupId>io.github.maneetbal</groupId>
  <artifactId>nat-hole</artifactId>
  <version>0.1.0</version>
</dependency>
```

Gradle:

```groovy
dependencies {
    implementation 'io.github.maneetbal:nat-hole:0.1.0'
}
```

If the server does not provide this dependency, shade it into your plugin JAR and relocate its package to avoid collisions with other plugins.

## Lifecycle pattern

Use the server scheduler to keep discovery and router I/O off the Minecraft main thread. This example illustrates the pattern; add imports and adapt logging/scheduler APIs to your target server version.

```java
public final class NetworkPlugin extends JavaPlugin {
    private NatHoleClient client;
    private PortMappingRequest request;
    private volatile PortMappingResult mapping;

    @Override
    public void onEnable() {
        client = NatHoleClient.builder().timeoutMillis(3000).build();
        request = PortMappingRequest.builder()
            .internalPort(25565).externalPort(25565)
            .protocol(TransportProtocol.TCP)
            .description("Minecraft Java server")
            .lifetimeSeconds(3600).build();

        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            try {
                mapping = client.map(request);
                getLogger().info("Mapped external port " + mapping.getExternalPort());
            } catch (NatHoleException ex) {
                getLogger().warning("Router mapping unavailable: " + ex.getMessage());
            }
        });
    }

    @Override
    public void onDisable() {
        final PortMappingResult active = mapping;
        if (active == null || client == null) return;
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            try {
                client.unmap(request, active);
            } catch (NatHoleException ex) {
                getLogger().warning("Could not remove router mapping: " + ex.getMessage());
            }
        });
    }
}
```

Do not block the server thread while mapping or unmapping. Make automatic mapping an explicit operator setting, request only the port/protocol the server uses, and handle unsupported routers gracefully. Plugin shutdown can cancel pending tasks, so applications needing deterministic cleanup should remove the mapping before the final shutdown sequence.

A successful mapping does not guarantee public reachability through CGNAT, double NAT, upstream firewall rules, or ISP filtering.
