package io.github.maneetbal.iupnp.internal;

import io.github.maneetbal.iupnp.*;
import java.net.*;

public final class NatPmpClient {
    private final InetAddress gateway;
    private final int timeout;
    public NatPmpClient(InetAddress gateway,int timeout) { this.gateway=gateway; this.timeout=timeout; }

    /** Sends the NAT-PMP public-address request; valid error replies still confirm NAT-PMP support. */
    public static InetAddress discoverExternalAddress(InetAddress gateway,int timeout) throws IupnpException {
        if (!(gateway instanceof Inet4Address)) throw new IupnpException("NAT-PMP requires an IPv4 gateway");
        byte[] b=DatagramSupport.exchange(gateway,new byte[] {0,0},timeout);
        if (b.length<12 || b[0]!=0 || (b[1]&255)!=128) throw new IupnpException("Invalid NAT-PMP address response");
        int code=DatagramSupport.u16(b,2);
        if (code==1) throw new IupnpException("NAT-PMP version 0 is unsupported");
        if (code!=0) return null;
        try { return InetAddress.getByAddress(new byte[] {b[8],b[9],b[10],b[11]}); }
        catch (UnknownHostException e) { throw new IupnpException("Invalid NAT-PMP external address",e); }
    }

    public PortMappingResult map(PortMappingRequest r) throws IupnpException {
        requireIpv4();
        int op=r.getProtocol().getIpProtocolNumber()==6 ? 1 : 2;
        byte[] b=DatagramSupport.exchange(gateway,packet(op,r.getInternalPort(),r.getExternalPort(),r.getLifetimeSeconds()),timeout);
        validate(b,op);
        return new PortMappingResult(MappingProtocol.NAT_PMP,r.getInternalPort(),DatagramSupport.u16(b,10),
                (int)Math.min(Integer.MAX_VALUE,DatagramSupport.u32(b,12)),null,null,gateway);
    }

    public void unmap(PortMappingRequest r,PortMappingResult m) throws IupnpException {
        requireIpv4();
        int op=r.getProtocol().getIpProtocolNumber()==6 ? 1 : 2;
        validate(DatagramSupport.exchange(gateway,packet(op,r.getInternalPort(),m.getExternalPort(),0),timeout),op);
    }

    private void requireIpv4() throws IupnpException {
        if (!(gateway instanceof Inet4Address)) throw new IupnpException("NAT-PMP requires an IPv4 gateway");
    }
    private static byte[] packet(int op,int internal,int external,long lease) {
        byte[] b=new byte[12]; b[1]=(byte)op;
        DatagramSupport.put16(b,4,internal); DatagramSupport.put16(b,6,external); DatagramSupport.put32(b,8,lease);
        return b;
    }
    private static void validate(byte[] b,int op) throws IupnpException {
        if (b.length<16 || b[0]!=0 || (b[1]&255)!=128+op) throw new IupnpException("Invalid NAT-PMP response");
        DatagramSupport.result(DatagramSupport.u16(b,2),"NAT-PMP");
    }
}
