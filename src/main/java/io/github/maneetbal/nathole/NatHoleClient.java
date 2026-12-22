package io.github.maneetbal.nathole;

import io.github.maneetbal.nathole.internal.NatPmpClient;
import io.github.maneetbal.nathole.internal.PcpClient;
import io.github.maneetbal.nathole.internal.UpnpIgdClient;
import java.net.InetAddress;
import java.net.UnknownHostException;

/** Main NAT-Hole API. Do network operations away from latency-sensitive threads. */
public final class NatHoleClient {
    private final InetAddress gateway;
    private final int timeout;
    private NatHoleClient(Builder b) { gateway=b.gateway; timeout=b.timeout; }
    public static Builder builder() { return new Builder(); }

    /** Tries UPnP, then PCP and NAT-PMP if a gateway was configured. */
    public PortMappingResult map(PortMappingRequest request) throws NatHoleException {
        NatHoleException failure;
        try { return mapWithProtocol(request, MappingProtocol.UPNP_IGD); }
        catch (NatHoleException ex) { failure=ex; }
        if (gateway != null) {
            try { return mapWithProtocol(request, MappingProtocol.PCP); }
            catch (NatHoleException ex) { failure.addSuppressed(ex); }
            try { return mapWithProtocol(request, MappingProtocol.NAT_PMP); }
            catch (NatHoleException ex) { failure.addSuppressed(ex); }
        }
        throw new NatHoleException("No supported NAT mapping protocol succeeded", failure);
    }

    public PortMappingResult mapWithProtocol(PortMappingRequest request, MappingProtocol protocol)
            throws NatHoleException {
        if (request == null || protocol == null) throw new IllegalArgumentException("request and protocol are required");
        switch (protocol) {
            case UPNP_IGD: return new UpnpIgdClient(timeout).map(request);
            case NAT_PMP: requireGateway(); return new NatPmpClient(gateway, timeout).map(request);
            case PCP: requireGateway(); return new PcpClient(gateway, timeout).map(request, null);
            default: throw new NatHoleException("Unsupported protocol: " + protocol);
        }
    }

    public void unmap(PortMappingRequest request, PortMappingResult mapping) throws NatHoleException {
        if (request == null || mapping == null) throw new IllegalArgumentException("request and mapping are required");
        switch (mapping.getProtocol()) {
            case UPNP_IGD: new UpnpIgdClient(timeout).unmap(request, mapping); break;
            case NAT_PMP: requireGateway(); new NatPmpClient(gateway, timeout).unmap(request, mapping); break;
            case PCP: requireGateway(); new PcpClient(gateway, timeout).unmap(request, mapping); break;
            default: throw new NatHoleException("Unsupported protocol: " + mapping.getProtocol());
        }
    }

    private void requireGateway() throws NatHoleException {
        if (gateway == null) throw new NatHoleException("gatewayAddress is required for PCP and NAT-PMP");
    }

    public static final class Builder {
        private InetAddress gateway;
        private int timeout=3000;
        public Builder gatewayAddress(String value) {
            try { gateway=InetAddress.getByName(value); }
            catch (UnknownHostException ex) { throw new IllegalArgumentException("Invalid gateway address", ex); }
            return this;
        }
        public Builder gatewayAddress(InetAddress value) {
            if (value == null) throw new IllegalArgumentException("gateway must not be null");
            gateway=value; return this;
        }
        public Builder timeoutMillis(int value) {
            if (value < 100 || value > 60000) throw new IllegalArgumentException("timeoutMillis must be 100-60000");
            timeout=value; return this;
        }
        public NatHoleClient build() { return new NatHoleClient(this); }
    }
}
