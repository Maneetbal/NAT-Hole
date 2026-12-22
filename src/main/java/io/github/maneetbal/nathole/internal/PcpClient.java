package io.github.maneetbal.nathole.internal;

import io.github.maneetbal.nathole.*;
import java.net.*;
import java.security.SecureRandom;

public final class PcpClient {
    private static final SecureRandom RANDOM=new SecureRandom();
    private final InetAddress gateway; private final int timeout;
    public PcpClient(InetAddress gateway,int timeout) { this.gateway=gateway; this.timeout=timeout; }

    public PortMappingResult map(PortMappingRequest r,byte[] oldNonce) throws NatHoleException {
        byte[] nonce=oldNonce==null?new byte[12]:oldNonce.clone();
        if(oldNonce==null) RANDOM.nextBytes(nonce);
        return parse(DatagramSupport.exchange(gateway,5351,packet(r,nonce,r.getLifetimeSeconds()),timeout),r,nonce);
    }
    public void unmap(PortMappingRequest r,PortMappingResult m) throws NatHoleException {
        byte[] nonce=m.getNonce();
        if(nonce==null) throw new NatHoleException("PCP nonce unavailable; cannot safely remove mapping");
        parse(DatagramSupport.exchange(gateway,5351,packet(r,nonce,0),timeout),r,nonce);
    }
    private byte[] packet(PortMappingRequest r,byte[] nonce,long lease) throws NatHoleException {
        if(gateway.isMulticastAddress()||gateway.isAnyLocalAddress()) throw new NatHoleException("PCP gateway must be unicast");
        byte[] local;
        try(DatagramSocket s=new DatagramSocket()) {
            s.connect(new InetSocketAddress(gateway,5351));
            byte[] raw=s.getLocalAddress().getAddress();
            if(raw.length==16) local=raw;
            else { local=new byte[16]; local[10]=(byte)255; local[11]=(byte)255; System.arraycopy(raw,0,local,12,4); }
        } catch(Exception ex) { throw new NatHoleException("Cannot determine local PCP client address",ex); }
        byte[] b=new byte[60]; b[0]=2; b[1]=1; DatagramSupport.put32(b,4,lease);
        System.arraycopy(local,0,b,8,16); System.arraycopy(nonce,0,b,24,12);
        b[36]=(byte)r.getProtocol().getIpProtocolNumber();
        DatagramSupport.put16(b,40,r.getInternalPort()); DatagramSupport.put16(b,42,r.getExternalPort());
        return b;
    }
    private PortMappingResult parse(byte[] b,PortMappingRequest r,byte[] nonce) throws NatHoleException {
        if(b.length<60||b[0]!=2||(b[1]&128)==0||(b[1]&127)!=1) throw new NatHoleException("Invalid PCP MAP response");
        DatagramSupport.result(b[3]&255,"PCP");
        for(int i=0;i<12;i++) if(b[24+i]!=nonce[i]) throw new NatHoleException("PCP nonce mismatch");
        int internal=DatagramSupport.u16(b,40), external=DatagramSupport.u16(b,42);
        long lease=DatagramSupport.u32(b,4); byte[] addr=new byte[16]; System.arraycopy(b,44,addr,0,16);
        try {
            boolean v4=true; for(int i=0;i<10;i++) if(addr[i]!=0) v4=false;
            v4=v4&&addr[10]==(byte)255&&addr[11]==(byte)255;
            InetAddress ip;
            if(v4) { byte[] a=new byte[4]; System.arraycopy(addr,12,a,0,4); ip=InetAddress.getByAddress(a); }
            else ip=InetAddress.getByAddress(addr);
            return new PortMappingResult(MappingProtocol.PCP,internal,external,(int)Math.min(Integer.MAX_VALUE,lease),ip,nonce);
        } catch(UnknownHostException ex) { throw new NatHoleException("Invalid PCP external address",ex); }
    }
}
