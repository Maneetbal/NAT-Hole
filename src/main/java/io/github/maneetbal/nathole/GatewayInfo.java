package io.github.maneetbal.nathole;

import java.net.InetAddress;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/** Immutable information about a gateway and the mapping protocols it answered. */
public final class GatewayInfo {
    private final InetAddress gatewayAddress;
    private final InetAddress localAddress;
    private final String interfaceName;
    private final Set<MappingProtocol> supportedProtocols;
    private final InetAddress externalAddress;

    public GatewayInfo(InetAddress gatewayAddress, InetAddress localAddress, String interfaceName,
            Set<MappingProtocol> supportedProtocols, InetAddress externalAddress) {
        if (gatewayAddress == null) {
            throw new IllegalArgumentException("gatewayAddress is required");
        }
        this.gatewayAddress = gatewayAddress;
        this.localAddress = localAddress;
        this.interfaceName = interfaceName;
        if (supportedProtocols == null || supportedProtocols.isEmpty()) {
            this.supportedProtocols = Collections.emptySet();
        } else {
            this.supportedProtocols = Collections.unmodifiableSet(EnumSet.copyOf(supportedProtocols));
        }
        this.externalAddress = externalAddress;
    }

    public InetAddress getGatewayAddress() {
        return gatewayAddress;
    }

    /** Local source address used to reach this gateway, or null if it could not be determined. */
    public InetAddress getLocalAddress() {
        return localAddress;
    }

    /** Operating-system network-interface name, or null when unavailable. */
    public String getInterfaceName() {
        return interfaceName;
    }

    /** Protocols that returned a valid discovery response. */
    public Set<MappingProtocol> getSupportedProtocols() {
        return supportedProtocols;
    }

    public boolean supports(MappingProtocol protocol) {
        return supportedProtocols.contains(protocol);
    }

    /** NAT-PMP external address, when the gateway supplied one during discovery. */
    public InetAddress getExternalAddress() {
        return externalAddress;
    }

    @Override
    public String toString() {
        return "GatewayInfo{gateway=" + gatewayAddress.getHostAddress()
                + ", interface=" + interfaceName
                + ", protocols=" + supportedProtocols + "}";
    }
}
