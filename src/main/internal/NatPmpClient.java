package io.github.that1tg.nmpflib.internal;

import io.github.that1tg.nmpflib.*;
import java.net.*;

public final class NatPmpClient {
    private final InetAddress gateway;
    private final int timeout;
    public NatPmpClient(InetAddress gateway,int timeout) { this.gateway=gateway; this.timeout=timeout; }

    /** Sends the NAT-PMP public-address request; valid error replies still confirm NAT-PMP support. */
    public static InetAddress discoverExternalAddress(InetAddress gateway,int timeout) throws NmpfException {
        if (!(gateway instanceof Inet4Address)) throw new NmpfException("NAT-PMP requires IPv4");
        byte[] b=DatagramSupport.exchange(gateway,new byte[] {0,0},timeout);
        if (b.length<12 || b[0]!=0 || (b[1]&255)!=128) throw new NmpfException("Invalid NAT-PMP address reply");
        int code=DatagramSupport.u16(b,2);
        if (code==1) throw new NmpfException("NAT-PMP v0 unsupported");
        if (code!=0) return null;
        try { return InetAddress.getByAddress(new byte[] {b[8],b[9],b[10],b[11]}); }
        catch (UnknownHostException e) { throw new NmpfException("Invalid NAT-PMP external IP",e); }
    }

    public PortMappingResult map(PortMappingRequest r) throws NmpfException {
        requireIpv4();
        int op=r.getProtocol().getIpProtocolNumber()==6 ? 1 : 2;
        byte[] b=DatagramSupport.exchange(gateway,packet(op,r.getInternalPort(),r.getExternalPort(),r.getLifetimeSeconds()),timeout);
        validate(b,op,r.getInternalPort(),r.getLifetimeSeconds()>0);
        return new PortMappingResult(MappingProtocol.NAT_PMP,r.getInternalPort(),DatagramSupport.u16(b,10),
                (int)Math.min(Integer.MAX_VALUE,DatagramSupport.u32(b,12)),null,null,gateway);
    }

    public void unmap(PortMappingRequest r,PortMappingResult m) throws NmpfException {
        requireIpv4();
        int op=r.getProtocol().getIpProtocolNumber()==6 ? 1 : 2;
        validate(DatagramSupport.exchange(gateway,packet(op,r.getInternalPort(),m.getExternalPort(),0),timeout),op,r.getInternalPort(),false);
    }

    private void requireIpv4() throws NmpfException {
        if (!(gateway instanceof Inet4Address)) throw new NmpfException("NAT-PMP requires an IPv4 gateway");
    }
    private static byte[] packet(int op,int internal,int external,long lease) {
        byte[] b=new byte[12]; b[1]=(byte)op;
        DatagramSupport.put16(b,4,internal); DatagramSupport.put16(b,6,external); DatagramSupport.put32(b,8,lease);
        return b;
    }
    static void validate(byte[] b,int op,int internalPort,boolean creating) throws NmpfException {
        if (b.length<16 || b[0]!=0 || (b[1]&255)!=128+op)
            throw new NmpfException("Invalid NAT-PMP reply");
        DatagramSupport.result(DatagramSupport.u16(b,2),"NAT-PMP");
        if (DatagramSupport.u16(b,8)!=internalPort)
            throw new NmpfException("NAT-PMP response internal port mismatch");
        if (creating && (DatagramSupport.u16(b,10)==0 || DatagramSupport.u32(b,12)==0))
            throw new NmpfException("NAT-PMP returned an empty mapping");
    }
}
