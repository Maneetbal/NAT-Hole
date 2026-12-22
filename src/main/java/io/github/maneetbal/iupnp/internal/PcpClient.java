package io.github.maneetbal.iupnp.internal;

import io.github.maneetbal.iupnp.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.Arrays;

public final class PcpClient {
    private static final SecureRandom RANDOM=new SecureRandom();
    private final InetAddress gateway;
    private final int timeout;
    public PcpClient(InetAddress gateway,int timeout) { this.gateway=gateway; this.timeout=timeout; }

    /** Sends PCP ANNOUNCE to verify PCP v2 support. */
    public static boolean probe(InetAddress gateway,int timeout) throws IupnpException {
        byte[] b=new byte[24]; b[0]=2;
        System.arraycopy(pcpAddress(DatagramSupport.localAddress(gateway)),0,b,8,16);
        byte[] response=DatagramSupport.exchange(gateway,b,timeout);
        if (response.length<24 || response[0]!=2 || (response[1]&255)!=128)
            throw new IupnpException("Invalid PCP ANNOUNCE response");
        return (response[3]&255)!=1;
    }

    public PortMappingResult map(PortMappingRequest r,byte[] oldNonce) throws IupnpException {
        byte[] nonce=oldNonce==null ? new byte[12] : oldNonce.clone();
        if (oldNonce==null) RANDOM.nextBytes(nonce);
        return parse(DatagramSupport.exchange(gateway,packet(r,nonce,r.getLifetimeSeconds()),timeout),nonce);
    }
    public void unmap(PortMappingRequest r,PortMappingResult m) throws IupnpException {
        byte[] nonce=m.getNonce();
        if (nonce==null) throw new IupnpException("PCP nonce unavailable; cannot safely remove mapping");
        parse(DatagramSupport.exchange(gateway,packet(r,nonce,0),timeout),nonce);
    }

    private byte[] packet(PortMappingRequest r,byte[] nonce,long lease) throws IupnpException {
        if (gateway.isMulticastAddress() || gateway.isAnyLocalAddress())
            throw new IupnpException("PCP gateway must be unicast");
        byte[] b=new byte[60]; b[0]=2; b[1]=1; DatagramSupport.put32(b,4,lease);
        System.arraycopy(pcpAddress(DatagramSupport.localAddress(gateway)),0,b,8,16);
        System.arraycopy(nonce,0,b,24,12); b[36]=(byte)r.getProtocol().getIpProtocolNumber();
        DatagramSupport.put16(b,40,r.getInternalPort()); DatagramSupport.put16(b,42,r.getExternalPort());
        return b;
    }

    private static byte[] pcpAddress(InetAddress a) {
        byte[] raw=a.getAddress();
        if (raw.length==16) return raw;
        byte[] b=new byte[16]; b[10]=b[11]=(byte)255; System.arraycopy(raw,0,b,12,4); return b;
    }

    private PortMappingResult parse(byte[] b,byte[] nonce) throws IupnpException {
        if (b.length<60 || b[0]!=2 || (b[1]&128)==0 || (b[1]&127)!=1)
            throw new IupnpException("Invalid PCP MAP response");
        DatagramSupport.result(b[3]&255,"PCP");
        if (!Arrays.equals(nonce,Arrays.copyOfRange(b,24,36))) throw new IupnpException("PCP nonce mismatch");
        byte[] raw=Arrays.copyOfRange(b,44,60);
        try {
            boolean mapped=raw[10]==(byte)255 && raw[11]==(byte)255;
            for (int i=0;i<10 && mapped;i++) mapped=raw[i]==0;
            InetAddress external=mapped ? InetAddress.getByAddress(Arrays.copyOfRange(raw,12,16))
                    : InetAddress.getByAddress(raw);
            return new PortMappingResult(MappingProtocol.PCP,DatagramSupport.u16(b,40),DatagramSupport.u16(b,42),
                    (int)Math.min(Integer.MAX_VALUE,DatagramSupport.u32(b,4)),external,nonce,gateway);
        } catch (UnknownHostException e) { throw new IupnpException("Invalid PCP external address",e); }
    }
}
