package io.github.maneetbal.nathole.internal;

import io.github.maneetbal.nathole.*;
import java.net.InetAddress;

public final class NatPmpClient {
    private final InetAddress gateway; private final int timeout;
    public NatPmpClient(InetAddress gateway,int timeout) { this.gateway=gateway; this.timeout=timeout; }
    public PortMappingResult map(PortMappingRequest r) throws NatHoleException {
        if (gateway.getAddress().length != 4) throw new NatHoleException("NAT-PMP requires an IPv4 gateway");
        int op=r.getProtocol().getIpProtocolNumber()==6?1:2;
        byte[] response=DatagramSupport.exchange(gateway,5351,packet(op,r.getInternalPort(),r.getExternalPort(),r.getLifetimeSeconds()),timeout);
        validate(response,op);
        return new PortMappingResult(MappingProtocol.NAT_PMP,r.getInternalPort(),
            DatagramSupport.u16(response,10),(int)Math.min(Integer.MAX_VALUE,DatagramSupport.u32(response,12)),null,null);
    }
    public void unmap(PortMappingRequest r,PortMappingResult m) throws NatHoleException {
        int op=r.getProtocol().getIpProtocolNumber()==6?1:2;
        validate(DatagramSupport.exchange(gateway,5351,packet(op,r.getInternalPort(),m.getExternalPort(),0),timeout),op);
    }
    private static byte[] packet(int op,int internal,int external,long lease) {
        byte[] b=new byte[12]; b[1]=(byte)op; DatagramSupport.put16(b,4,internal);
        DatagramSupport.put16(b,6,external); DatagramSupport.put32(b,8,lease); return b;
    }
    private static void validate(byte[] b,int op) throws NatHoleException {
        if (b.length<16 || b[0]!=0 || (b[1]&255)!=128+op) throw new NatHoleException("Invalid NAT-PMP response");
        DatagramSupport.result(DatagramSupport.u16(b,2),"NAT-PMP");
    }
}
