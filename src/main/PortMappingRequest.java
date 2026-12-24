package io.github.that1tg.nmpflib;

/** Immutable description of a requested inbound mapping. */
public final class PortMappingRequest {
    private final int internalPort, externalPort, lifetimeSeconds;
    private final TransportProtocol protocol;
    private final String description;

    private PortMappingRequest(Builder b) {
        this(b.internalPort,b.externalPort,b.lifetime,b.protocol,b.description);
    }
    private PortMappingRequest(int internalPort,int externalPort,int lifetimeSeconds,
            TransportProtocol protocol,String description) {
        this.internalPort=internalPort; this.externalPort=externalPort; this.lifetimeSeconds=lifetimeSeconds;
        this.protocol=protocol; this.description=description;
    }
    public static Builder builder() { return new Builder(); }

    /** Creates a default one-hour mapping without allocating a Builder. */
    public static PortMappingRequest of(int internalPort,int externalPort,
            TransportProtocol protocol,String description) {
        port(internalPort,"internalPort");
        port(externalPort,"externalPort");
        if (protocol == null) throw new IllegalArgumentException("protocol is required");
        if (description == null || description.trim().isEmpty() || description.length() > 64)
            throw new IllegalArgumentException("description must contain 1-64 characters");
        return new PortMappingRequest(internalPort,externalPort,3600,protocol,description);
    }

    private static void port(int p,String name) {
        if (p < 1 || p > 65535) throw new IllegalArgumentException(name + " must be 1-65535");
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

    }
}
