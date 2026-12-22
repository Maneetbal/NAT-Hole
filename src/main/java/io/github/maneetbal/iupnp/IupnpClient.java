package io.github.maneetbal.iupnp;

import io.github.maneetbal.iupnp.internal.*;
import java.net.*;
import java.util.List;

/** Main iUPnP API. Run network operations off latency-sensitive threads. */
public final class IupnpClient {
    private final InetAddress gateway;
    private final int timeout;
    private IupnpClient(Builder b) { gateway=b.gateway; timeout=b.timeout; }
    public static Builder builder() { return new Builder(); }

    /** Discovers UPnP devices and probes routed gateways for PCP/NAT-PMP. */
    public List<GatewayInfo> discoverGateways() throws IupnpException {
        return GatewayDiscovery.discover(timeout,gateway);
    }

    /** Tries UPnP, PCP, then NAT-PMP. */
    public PortMappingResult map(PortMappingRequest request) throws IupnpException {
        check(request);
        IupnpException failure;
        try { return mapWithProtocol(request,MappingProtocol.UPNP_IGD); }
        catch (IupnpException e) { failure=e; }

        if (gateway!=null) {
            for (MappingProtocol p:new MappingProtocol[] {MappingProtocol.PCP,MappingProtocol.NAT_PMP})
                try { return mapOn(request,p,gateway); } catch (IupnpException e) { failure.addSuppressed(e); }
        } else try {
            List<GatewayInfo> found=discoverGateways();
            for (MappingProtocol p:new MappingProtocol[] {MappingProtocol.PCP,MappingProtocol.NAT_PMP})
                for (GatewayInfo g:found) if (g.supports(p))
                    try { return mapOn(request,p,g.getGatewayAddress()); }
                    catch (IupnpException e) { failure.addSuppressed(e); }
        } catch (IupnpException e) { failure.addSuppressed(e); }
        throw new IupnpException("No supported mapping protocol succeeded",failure);
    }

    public PortMappingResult mapWithProtocol(PortMappingRequest request,MappingProtocol protocol)
            throws IupnpException {
        check(request);
        if (protocol==null) throw new IllegalArgumentException("protocol is required");
        if (protocol==MappingProtocol.UPNP_IGD) return new UpnpIgdClient(timeout).map(request);
        if (gateway!=null) return mapOn(request,protocol,gateway);
        IupnpException failure=null;
        for (GatewayInfo g:discoverGateways()) if (g.supports(protocol))
            try { return mapOn(request,protocol,g.getGatewayAddress()); }
            catch (IupnpException e) { failure=e; }
        throw new IupnpException("No discovered gateway supports "+protocol,failure);
    }

    public void unmap(PortMappingRequest request,PortMappingResult mapping) throws IupnpException {
        check(request);
        if (mapping==null) throw new IllegalArgumentException("mapping is required");
        if (mapping.getProtocol()==MappingProtocol.UPNP_IGD) {
            new UpnpIgdClient(timeout).unmap(request,mapping); return;
        }
        InetAddress target=mapping.getGatewayAddress()!=null ? mapping.getGatewayAddress() : gateway;
        if (target!=null) { unmapOn(request,mapping,target); return; }
        IupnpException failure=null;
        for (GatewayInfo g:discoverGateways()) if (g.supports(mapping.getProtocol()))
            try { unmapOn(request,mapping,g.getGatewayAddress()); return; }
            catch (IupnpException e) { failure=e; }
        throw new IupnpException("Could not find the gateway that owns this mapping",failure);
    }

    private PortMappingResult mapOn(PortMappingRequest r,MappingProtocol p,InetAddress g)
            throws IupnpException {
        if (p==MappingProtocol.PCP) return new PcpClient(g,timeout).map(r,null);
        if (p==MappingProtocol.NAT_PMP) return new NatPmpClient(g,timeout).map(r);
        throw new IupnpException("Unsupported mapping protocol: "+p);
    }
    private void unmapOn(PortMappingRequest r,PortMappingResult m,InetAddress g) throws IupnpException {
        if (m.getProtocol()==MappingProtocol.PCP) new PcpClient(g,timeout).unmap(r,m);
        else if (m.getProtocol()==MappingProtocol.NAT_PMP) new NatPmpClient(g,timeout).unmap(r,m);
        else throw new IupnpException("Unsupported mapping protocol: "+m.getProtocol());
    }
    private static void check(PortMappingRequest r) {
        if (r==null) throw new IllegalArgumentException("request is required");
    }

    public static final class Builder {
        private InetAddress gateway;
        private int timeout=3000;
        public Builder gatewayAddress(String address) {
            try { gateway=InetAddress.getByName(address); }
            catch (UnknownHostException e) { throw new IllegalArgumentException("Invalid gateway address",e); }
            return this;
        }
        public Builder gatewayAddress(InetAddress address) {
            if (address==null) throw new IllegalArgumentException("gateway must not be null");
            gateway=address; return this;
        }
        public Builder timeoutMillis(int value) {
            if (value<100 || value>60000) throw new IllegalArgumentException("timeoutMillis must be 100-60000");
            timeout=value; return this;
        }
        public IupnpClient build() { return new IupnpClient(this); }
    }
}
