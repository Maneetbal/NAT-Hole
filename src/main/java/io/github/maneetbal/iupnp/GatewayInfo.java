package io.github.maneetbal.iupnp;

import java.net.InetAddress;
import java.util.*;

/** Immutable details about a discovered gateway. */
public final class GatewayInfo {
    private final InetAddress gateway, local, external;
    private final String interfaceName;
    private final Set<MappingProtocol> protocols;

    public GatewayInfo(InetAddress gateway, InetAddress local, String interfaceName,
            Set<MappingProtocol> protocols, InetAddress external) {
        if (gateway == null) throw new IllegalArgumentException("gateway is required");
        this.gateway=gateway; this.local=local; this.interfaceName=interfaceName; this.external=external;
        this.protocols=protocols == null || protocols.isEmpty() ? Collections.<MappingProtocol>emptySet()
                : Collections.unmodifiableSet(EnumSet.copyOf(protocols));
    }
    public InetAddress getGatewayAddress() { return gateway; }
    public InetAddress getLocalAddress() { return local; }
    public String getInterfaceName() { return interfaceName; }
    public Set<MappingProtocol> getSupportedProtocols() { return protocols; }
    public boolean supports(MappingProtocol protocol) { return protocols.contains(protocol); }
    public InetAddress getExternalAddress() { return external; }
    @Override public String toString() {
        return "GatewayInfo{gateway=" + gateway.getHostAddress() + ", interface=" + interfaceName
                + ", protocols=" + protocols + "}";
    }
}
