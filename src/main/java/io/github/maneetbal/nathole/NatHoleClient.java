package io.github.maneetbal.nathole;

import io.github.maneetbal.nathole.internal.GatewayDiscovery;
import io.github.maneetbal.nathole.internal.NatPmpClient;
import io.github.maneetbal.nathole.internal.PcpClient;
import io.github.maneetbal.nathole.internal.UpnpIgdClient;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;

/** Main NAT-Hole API. Do network operations away from latency-sensitive threads. */
public final class NatHoleClient {
    private final InetAddress gateway;
    private final int timeout;

    private NatHoleClient(Builder builder) {
        gateway = builder.gateway;
        timeout = builder.timeout;
    }

    public static Builder builder() {
        return new Builder();
    }

    /**
     * Discovers compatible gateways on the active network interfaces. UPnP is
     * searched through SSDP; PCP and NAT-PMP are probed at default gateways
     * obtained from the operating-system routing table.
     *
     * @return immutable gateway results; an empty list means no supported gateway replied
     */
    public List<GatewayInfo> discoverGateways() throws NatHoleException {
        return GatewayDiscovery.discover(timeout, gateway);
    }

    /** Tries UPnP first, then PCP and NAT-PMP on gateways that answered discovery. */
    public PortMappingResult map(PortMappingRequest request) throws NatHoleException {
        if (request == null) {
            throw new IllegalArgumentException("request is required");
        }
        NatHoleException failure;
        try {
            return mapWithProtocol(request, MappingProtocol.UPNP_IGD);
        } catch (NatHoleException ex) {
            failure = ex;
        }

        if (gateway != null) {
            try {
                return mapWithProtocol(request, MappingProtocol.PCP);
            } catch (NatHoleException ex) {
                failure.addSuppressed(ex);
            }
            try {
                return mapWithProtocol(request, MappingProtocol.NAT_PMP);
            } catch (NatHoleException ex) {
                failure.addSuppressed(ex);
            }
            throw new NatHoleException("No supported NAT mapping protocol succeeded", failure);
        }

        List<GatewayInfo> gateways = discoverGateways();
        MappingProtocol[] fallback = new MappingProtocol[] {
            MappingProtocol.PCP, MappingProtocol.NAT_PMP
        };
        for (MappingProtocol protocol : fallback) {
            for (GatewayInfo info : gateways) {
                if (!info.supports(protocol)) {
                    continue;
                }
                try {
                    return mapOnGateway(request, protocol, info.getGatewayAddress());
                } catch (NatHoleException ex) {
                    failure.addSuppressed(ex);
                }
            }
        }
        throw new NatHoleException("No discovered gateway supports a working NAT mapping protocol", failure);
    }

    public PortMappingResult mapWithProtocol(PortMappingRequest request, MappingProtocol protocol)
            throws NatHoleException {
        if (request == null || protocol == null) {
            throw new IllegalArgumentException("request and protocol are required");
        }
        if (protocol == MappingProtocol.UPNP_IGD) {
            return new UpnpIgdClient(timeout).map(request);
        }
        if (gateway != null) {
            return mapOnGateway(request, protocol, gateway);
        }

        for (GatewayInfo info : discoverGateways()) {
            if (info.supports(protocol)) {
                try {
                    return mapOnGateway(request, protocol, info.getGatewayAddress());
                } catch (NatHoleException ignored) {
                    // Try another compatible gateway/interface.
                }
            }
        }
        throw new NatHoleException("No discovered gateway supports " + protocol);
    }

    private PortMappingResult mapOnGateway(PortMappingRequest request, MappingProtocol protocol,
            InetAddress targetGateway) throws NatHoleException {
        if (targetGateway == null) {
            throw new NatHoleException("A gateway address is required for " + protocol);
        }
        switch (protocol) {
            case NAT_PMP:
                return new NatPmpClient(targetGateway, timeout).map(request);
            case PCP:
                return new PcpClient(targetGateway, timeout).map(request, null);
            default:
                throw new NatHoleException("Unsupported protocol: " + protocol);
        }
    }

    public void unmap(PortMappingRequest request, PortMappingResult mapping) throws NatHoleException {
        if (request == null || mapping == null) {
            throw new IllegalArgumentException("request and mapping are required");
        }
        switch (mapping.getProtocol()) {
            case UPNP_IGD:
                new UpnpIgdClient(timeout).unmap(request, mapping);
                break;
            case NAT_PMP:
            case PCP:
                unmapDatagramProtocol(request, mapping);
                break;
            default:
                throw new NatHoleException("Unsupported protocol: " + mapping.getProtocol());
        }
    }

    private void unmapDatagramProtocol(PortMappingRequest request, PortMappingResult mapping)
            throws NatHoleException {
        InetAddress target = mapping.getGatewayAddress() != null ? mapping.getGatewayAddress() : gateway;
        if (target != null) {
            unmapOnGateway(request, mapping, target);
            return;
        }
        NatHoleException failure = null;
        for (GatewayInfo info : discoverGateways()) {
            if (!info.supports(mapping.getProtocol())) {
                continue;
            }
            try {
                unmapOnGateway(request, mapping, info.getGatewayAddress());
                return;
            } catch (NatHoleException ex) {
                if (failure == null) {
                    failure = ex;
                } else {
                    failure.addSuppressed(ex);
                }
            }
        }
        throw new NatHoleException("Could not rediscover the gateway that owns this mapping", failure);
    }

    private void unmapOnGateway(PortMappingRequest request, PortMappingResult mapping, InetAddress target)
            throws NatHoleException {
        if (mapping.getProtocol() == MappingProtocol.NAT_PMP) {
            new NatPmpClient(target, timeout).unmap(request, mapping);
        } else {
            new PcpClient(target, timeout).unmap(request, mapping);
        }
    }

    public static final class Builder {
        private InetAddress gateway;
        private int timeout = 3000;

        public Builder gatewayAddress(String value) {
            try {
                gateway = InetAddress.getByName(value);
            } catch (UnknownHostException ex) {
                throw new IllegalArgumentException("Invalid gateway address", ex);
            }
            return this;
        }

        public Builder gatewayAddress(InetAddress value) {
            if (value == null) {
                throw new IllegalArgumentException("gateway must not be null");
            }
            gateway = value;
            return this;
        }

        public Builder timeoutMillis(int value) {
            if (value < 100 || value > 60000) {
                throw new IllegalArgumentException("timeoutMillis must be 100-60000");
            }
            timeout = value;
            return this;
        }

        public NatHoleClient build() {
            return new NatHoleClient(this);
        }
    }
}
