package io.github.that1tg.nmpflib;

/** Immutable description of a requested inbound mapping. */
public final class PortMappingRequest {
    private final int internalPort, externalPort, lifetimeSeconds;
    private final TransportProtocol protocol;
    private final String description;

    private PortMappingRequest(Builder b) {
        internalPort=b.internalPort; externalPort=b.externalPort; lifetimeSeconds=b.lifetime;
        protocol=b.protocol; description=b.description;
    }
    private PortMappingRequest(int port,TransportProtocol protocol,String description) {
        if (port<1 || port>65535) throw new IllegalArgumentException("port must be 1-65535");
        if (protocol==null) throw new IllegalArgumentException("protocol is required");
        if (description==null || description.trim().isEmpty() || description.length()>64)
            throw new IllegalArgumentException("description must contain 1-64 characters");
        internalPort=externalPort=port; lifetimeSeconds=3600;
        this.protocol=protocol; this.description=description;
    }
    public static Builder builder() { return new Builder(); }
    public static PortMappingRequest of(int port,TransportProtocol protocol,String description) {
        return new PortMappingRequest(port,protocol,description);
    }
    /** Returns the same mapping request with a router-assigned external port. */
    public PortMappingRequest withExternalPort(int port) {
        if (port<1 || port>65535) throw new IllegalArgumentException("externalPort must be 1-65535");
        return new PortMappingRequest(internalPort,port,lifetimeSeconds,protocol,description);
    }
    private PortMappingRequest(int internal,int external,int lifetime,TransportProtocol protocol,String description) {
        internalPort=internal; externalPort=external; lifetimeSeconds=lifetime;
        this.protocol=protocol; this.description=description;
    }
    public int getInternalPort() { return internalPort; }
    public int getExternalPort() { return externalPort; }
    public int getLifetimeSeconds() { return lifetimeSeconds; }
    public TransportProtocol getProtocol() { return protocol; }
    public String getDescription() { return description; }

    public static final class Builder {
        private int internalPort, externalPort, lifetime=3600;
        private TransportProtocol protocol=TransportProtocol.TCP;
        private String description="NMPF";

        public Builder internalPort(int v) { internalPort=v; return this; }
        public Builder externalPort(int v) { externalPort=v; return this; }
        public Builder lifetimeSeconds(int v) { lifetime=v; return this; }
        public Builder protocol(TransportProtocol v) { protocol=v; return this; }
        public Builder description(String v) { description=v; return this; }
        public PortMappingRequest build() {
            port(internalPort, "internalPort"); port(externalPort, "externalPort");
            if (protocol == null) throw new IllegalArgumentException("protocol is required");
            if (description == null || description.trim().isEmpty() || description.length() > 64)
                throw new IllegalArgumentException("description must contain 1-64 characters");
            if (lifetime < 1) throw new IllegalArgumentException("lifetimeSeconds must be positive");
            return new PortMappingRequest(this);
        }
        private static void port(int p, String name) {
            if (p < 1 || p > 65535) throw new IllegalArgumentException(name + " must be 1-65535");
        }
    }
}
