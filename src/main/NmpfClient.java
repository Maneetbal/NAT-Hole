package io.github.that1tg.nmpflib;

import io.github.that1tg.nmpflib.internal.*;
import java.net.*;
import java.util.List;

/** Main NMPF API. Run network operations off latency-sensitive threads. */
public final class NmpfClient {
    private final InetAddress gateway;
    private final MappingProtocol mappingProtocol;
    private final int timeout;
    private NmpfClient(Builder b) { gateway=b.gateway; mappingProtocol=b.mappingProtocol; timeout=b.timeout; }
    public static Builder builder() { return new Builder(); }

    /** Discovers UPnP devices and probes routed gateways for PCP/NAT-PMP. */
    public List<GatewayInfo> discoverGateways() throws NmpfException {
        return GatewayDiscovery.discover(timeout,gateway);
    }

    /** Tries UPnP, PCP, then NAT-PMP. */
    public PortMappingResult map(PortMappingRequest request) throws NmpfException {
        check(request);
        if (mappingProtocol!=null) return mapWithProtocol(request,mappingProtocol);
        NmpfException failure;
        try { return mapWithProtocol(request,MappingProtocol.UPNP_IGD); }
        catch (NmpfException e) { failure=e; }

        if (gateway!=null) {
            for (MappingProtocol p:new MappingProtocol[] {MappingProtocol.PCP,MappingProtocol.NAT_PMP})
                try { return mapOn(request,p,gateway); } catch (NmpfException e) { failure.addSuppressed(e); }
        } else try {
            List<GatewayInfo> found=discoverGateways();
            for (MappingProtocol p:new MappingProtocol[] {MappingProtocol.PCP,MappingProtocol.NAT_PMP})
                for (GatewayInfo g:found) if (g.supports(p))
                    try { return mapOn(request,p,g.getGatewayAddress()); }
                    catch (NmpfException e) { failure.addSuppressed(e); }
        } catch (NmpfException e) { failure.addSuppressed(e); }
        throw new NmpfException("No supported mapping protocol succeeded",failure);
    }

    public PortMappingResult mapWithProtocol(PortMappingRequest request,MappingProtocol protocol)
            throws NmpfException {
        check(request);
        if (protocol==null) throw new IllegalArgumentException("protocol is required");
        if (protocol==MappingProtocol.UPNP_IGD) return new UpnpIgdClient(timeout).map(request,gateway);
        if (gateway!=null) return mapOn(request,protocol,gateway);
        NmpfException failure=null;
        for (GatewayInfo g:discoverGateways()) if (g.supports(protocol))
            try { return mapOn(request,protocol,g.getGatewayAddress()); }
            catch (NmpfException e) { failure=e; }
        throw new NmpfException("No discovered gateway supports "+protocol,failure);
    }

    /** Renews a mapping while retaining its original gateway and PCP nonce. */
    public PortMappingResult renew(PortMappingRequest request,PortMappingResult mapping) throws NmpfException {
        check(request);
        if (mapping==null) throw new IllegalArgumentException("mapping is required");
        MappingProtocol protocol=mapping.getProtocol();
        if (protocol==MappingProtocol.UPNP_IGD)
            return new UpnpIgdClient(timeout).map(request,mapping.getGatewayAddress());
        InetAddress target=mapping.getGatewayAddress()!=null ? mapping.getGatewayAddress() : gateway;
        if (target==null) throw new NmpfException("The original mapping gateway is unavailable");
        if (protocol==MappingProtocol.PCP)
            return new PcpClient(target,timeout).map(request,mapping.getNonce());
        if (protocol==MappingProtocol.NAT_PMP)
            return new NatPmpClient(target,timeout).map(request);
        throw new NmpfException("Unsupported mapping protocol: "+protocol);
    }

    public void unmap(PortMappingRequest request,PortMappingResult mapping) throws NmpfException {
        check(request);
        if (mapping==null) throw new IllegalArgumentException("mapping is required");
        if (mapping.getProtocol()==MappingProtocol.UPNP_IGD) {
            new UpnpIgdClient(timeout).unmap(request,mapping); return;
        }
        InetAddress target=mapping.getGatewayAddress()!=null ? mapping.getGatewayAddress() : gateway;
        if (target!=null) { unmapOn(request,mapping,target); return; }
        NmpfException failure=null;
        for (GatewayInfo g:discoverGateways()) if (g.supports(mapping.getProtocol()))
            try { unmapOn(request,mapping,g.getGatewayAddress()); return; }
            catch (NmpfException e) { failure=e; }
        throw new NmpfException("Could not find the gateway that owns this mapping",failure);
    }

    private PortMappingResult mapOn(PortMappingRequest r,MappingProtocol p,InetAddress g)
            throws NmpfException {
        if (p==MappingProtocol.PCP) return new PcpClient(g,timeout).map(r,null);
        if (p==MappingProtocol.NAT_PMP) return new NatPmpClient(g,timeout).map(r);
        throw new NmpfException("Unsupported mapping protocol: "+p);
    }
    private void unmapOn(PortMappingRequest r,PortMappingResult m,InetAddress g) throws NmpfException {
        if (m.getProtocol()==MappingProtocol.PCP) new PcpClient(g,timeout).unmap(r,m);
        else if (m.getProtocol()==MappingProtocol.NAT_PMP) new NatPmpClient(g,timeout).unmap(r,m);
        else throw new NmpfException("Unsupported mapping protocol: "+m.getProtocol());
    }
    private static void check(PortMappingRequest r) {
        if (r==null) throw new IllegalArgumentException("request is required");
    }

    public static final class Builder {
        private InetAddress gateway;
        private MappingProtocol mappingProtocol;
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
        public Builder mappingProtocol(MappingProtocol value) {
            if (value==null) throw new IllegalArgumentException("mappingProtocol must not be null");
            mappingProtocol=value; return this;
        }
        public Builder timeoutMillis(int value) {
            if (value<100 || value>60000) throw new IllegalArgumentException("timeoutMillis must be 100-60000");
            timeout=value; return this;
        }
        public NmpfClient build() { return new NmpfClient(this); }
    }
}
