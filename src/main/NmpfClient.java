package io.github.that1tg.nmpflib;

import io.github.that1tg.nmpflib.internal.GatewayDiscovery;
import io.github.that1tg.nmpflib.internal.UpnpIgdClient;
import java.net.*;
import java.util.List;

/** UPnP IGD port-mapping client. Run network operations off latency-sensitive threads. */
public final class NmpfClient {
    private final InetAddress gateway;
    private final int timeout;
    private NmpfClient(InetAddress gateway,int timeout) { this.gateway=gateway; this.timeout=timeout; }
    private NmpfClient(Builder b) { this(b.gateway,b.timeout); }
    public static Builder builder() { return new Builder(); }
    public static NmpfClient create() { return new NmpfClient(null,3000); }

    public static NmpfClient forGateway(String address) {
        if (address==null || address.trim().isEmpty()) throw new IllegalArgumentException("Invalid gateway");
        try { return new NmpfClient(InetAddress.getByName(address.trim()),3000); }
        catch (UnknownHostException e) { throw new IllegalArgumentException("Invalid gateway",e); }
    }

    public List<GatewayInfo> discoverGateways() throws NmpfException {
        return GatewayDiscovery.discover(timeout,gateway);
    }

    public PortMappingResult map(PortMappingRequest request) throws NmpfException {
        check(request);
        return new UpnpIgdClient(timeout).map(request,gateway);
    }

    public PortMappingResult mapWithProtocol(PortMappingRequest request,MappingProtocol protocol)
            throws NmpfException {
        check(request);
        if (protocol!=MappingProtocol.UPNP_IGD) throw new IllegalArgumentException("Unsupported protocol");
        return map(request);
    }

    public PortMappingResult renew(PortMappingRequest request,PortMappingResult mapping) throws NmpfException {
        check(request);
        if (mapping==null) throw new IllegalArgumentException("mapping is required");
        if (mapping.getProtocol()!=MappingProtocol.UPNP_IGD)
            throw new NmpfException("Unsupported mapping protocol");
        return new UpnpIgdClient(timeout).map(request,mapping.getGatewayAddress());
    }

    public void unmap(PortMappingRequest request,PortMappingResult mapping) throws NmpfException {
        check(request);
        if (mapping==null) throw new IllegalArgumentException("mapping is required");
        if (mapping.getProtocol()!=MappingProtocol.UPNP_IGD)
            throw new NmpfException("Unsupported mapping protocol");
        new UpnpIgdClient(timeout).unmap(request,mapping);
    }

    private static void check(PortMappingRequest request) {
        if (request==null) throw new IllegalArgumentException("request is required");
    }

    public static final class Builder {
        private InetAddress gateway;
        private int timeout=3000;
        public Builder gatewayAddress(String address) {
            try { gateway=InetAddress.getByName(address); }
            catch (UnknownHostException e) { throw new IllegalArgumentException("Invalid gateway",e); }
            return this;
        }
        public Builder gatewayAddress(InetAddress address) {
            if (address==null) throw new IllegalArgumentException("gateway required");
            gateway=address; return this;
        }
        public Builder timeoutMillis(int value) {
            if (value<100 || value>60000) throw new IllegalArgumentException("timeoutMillis out of range");
            timeout=value; return this;
        }
        public NmpfClient build() { return new NmpfClient(this); }
    }
}
