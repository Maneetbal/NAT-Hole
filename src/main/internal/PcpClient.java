package io.github.that1tg.nmpflib.internal;

import io.github.that1tg.nmpflib.*;
import java.net.*;
import java.security.SecureRandom;
import java.util.Arrays;

public final class PcpClient {
    private static final SecureRandom RANDOM=new SecureRandom();
    private final InetAddress gateway;
    private final int timeout;
    public PcpClient(InetAddress gateway,int timeout) { this.gateway=gateway; this.timeout=timeout; }

    /** Sends PCP ANNOUNCE to verify PCP v2 support. */
    public static boolean probe(InetAddress gateway,int timeout) throws NmpfException {
        byte[] b=new byte[24]; b[0]=2;
        System.arraycopy(pcpAddress(DatagramSupport.localAddress(gateway)),0,b,8,16);
        byte[] response=DatagramSupport.exchange(gateway,b,timeout);
        if (response.length<24 || response[0]!=2 || (response[1]&255)!=128)
            throw new NmpfException("Invalid PCP ANNOUNCE");
        return (response[3]&255)!=1;
    }

    public PortMappingResult map(PortMappingRequest r,byte[] oldNonce) throws NmpfException {
        if (r==null) throw new IllegalArgumentException("request is required");
        if (oldNonce!=null && oldNonce.length!=12) throw new NmpfException("Invalid PCP nonce");
        byte[] nonce=oldNonce==null ? new byte[12] : oldNonce.clone();
        if (oldNonce==null) RANDOM.nextBytes(nonce);
        return parse(DatagramSupport.exchange(gateway,packet(r,nonce,r.getLifetimeSeconds(),null),timeout),
                nonce,r,true);
    }

    /** Renews using the assigned external address and port to help recreate lost gateway state. */
    public PortMappingResult renew(PortMappingRequest request,PortMappingResult mapping) throws NmpfException {
        if (request==null) throw new IllegalArgumentException("request is required");
        if (mapping==null) throw new IllegalArgumentException("mapping is required");
        byte[] nonce=mapping.getNonce();
        if (nonce==null) throw new NmpfException("PCP nonce unavailable; renewal skipped");
        return parse(DatagramSupport.exchange(gateway,
                packet(request,nonce,request.getLifetimeSeconds(),mapping.getExternalAddress()),timeout),
                nonce,request,true);
    }

    public void unmap(PortMappingRequest r,PortMappingResult m) throws NmpfException {
        if (r==null) throw new IllegalArgumentException("request is required");
        if (m==null) throw new IllegalArgumentException("mapping is required");
        byte[] nonce=m.getNonce();
        if (nonce==null) throw new NmpfException("PCP nonce unavailable; cleanup skipped");
        PortMappingRequest mapped=r.withExternalPort(m.getExternalPort());
        parse(DatagramSupport.exchange(gateway,packet(mapped,nonce,0,m.getExternalAddress()),timeout),
                nonce,mapped,false);
    }

    byte[] packet(PortMappingRequest r,byte[] nonce,long lease,InetAddress suggestedExternal)
            throws NmpfException {
        if (r==null || nonce==null || nonce.length!=12)
            throw new NmpfException("Invalid PCP MAP request state");
        if (gateway.isMulticastAddress() || gateway.isAnyLocalAddress())
            throw new NmpfException("PCP gateway not unicast");
        byte[] b=new byte[60]; b[0]=2; b[1]=1; DatagramSupport.put32(b,4,lease);
        System.arraycopy(pcpAddress(DatagramSupport.localAddress(gateway)),0,b,8,16);
        System.arraycopy(nonce,0,b,24,12); b[36]=(byte)r.getProtocol().getIpProtocolNumber();
        DatagramSupport.put16(b,40,r.getInternalPort()); DatagramSupport.put16(b,42,r.getExternalPort());
        if (suggestedExternal!=null)
            System.arraycopy(pcpAddress(suggestedExternal),0,b,44,16);
        return b;
    }

    private static byte[] pcpAddress(InetAddress a) {
        byte[] raw=a.getAddress();
        if (raw.length==16) return raw;
        byte[] b=new byte[16]; b[10]=b[11]=(byte)255; System.arraycopy(raw,0,b,12,4); return b;
    }

    PortMappingResult parse(byte[] b,byte[] nonce,PortMappingRequest request,boolean creating)
            throws NmpfException {
        if (request==null || nonce==null || nonce.length!=12)
            throw new NmpfException("Invalid PCP MAP request state");
        if (b.length<60 || b[0]!=2 || (b[1]&128)==0 || (b[1]&127)!=1)
            throw new NmpfException("Invalid PCP MAP");
        DatagramSupport.result(b[3]&255,"PCP");
        if (!Arrays.equals(nonce,Arrays.copyOfRange(b,24,36))) throw new NmpfException("PCP nonce mismatch");
        if ((b[36]&255)!=request.getProtocol().getIpProtocolNumber()
                || DatagramSupport.u16(b,40)!=request.getInternalPort())
            throw new NmpfException("PCP MAP response does not match requested protocol or internal port");
        long lifetime=DatagramSupport.u32(b,4);
        int externalPort=DatagramSupport.u16(b,42);
        if (creating && (lifetime==0 || externalPort==0))
            throw new NmpfException("PCP MAP returned an empty mapping");
        byte[] raw=Arrays.copyOfRange(b,44,60);
        try {
            boolean mapped=raw[10]==(byte)255 && raw[11]==(byte)255;
            for (int i=0;i<10 && mapped;i++) mapped=raw[i]==0;
            InetAddress external=mapped ? InetAddress.getByAddress(Arrays.copyOfRange(raw,12,16))
                    : InetAddress.getByAddress(raw);
            return new PortMappingResult(MappingProtocol.PCP,request.getInternalPort(),externalPort,
                    (int)Math.min(Integer.MAX_VALUE,lifetime),external,nonce,gateway);
        } catch (UnknownHostException e) { throw new NmpfException("Invalid PCP external IP",e); }
    }
}
