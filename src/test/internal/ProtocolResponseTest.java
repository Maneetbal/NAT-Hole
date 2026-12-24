package io.github.that1tg.nmpflib.internal;

import io.github.that1tg.nmpflib.*;
import java.net.InetAddress;
import org.junit.Test;
import static org.junit.Assert.*;

public class ProtocolResponseTest {
    private static final byte[] NONCE={1,2,3,4,5,6,7,8,9,10,11,12};

    @Test public void acceptsPcpMapResponseWithEchoedFields() throws Exception {
        PortMappingRequest request=request(TransportProtocol.TCP);
        PcpClient client=new PcpClient(InetAddress.getByName("192.168.1.1"),1000);
        PortMappingResult result=client.parse(pcpReply(6,25565,32000,3600),NONCE,request,true);
        assertEquals(25565,result.getInternalPort());
        assertEquals(32000,result.getExternalPort());
        assertEquals(3600,result.getLifetimeSeconds());
        assertEquals("198.51.100.8",result.getExternalAddress().getHostAddress());
    }

    @Test public void rejectsPcpMapResponseWithWrongProtocol() throws Exception {
        PortMappingRequest request=request(TransportProtocol.TCP);
        PcpClient client=new PcpClient(InetAddress.getByName("192.168.1.1"),1000);
        try {
            client.parse(pcpReply(17,25565,32000,3600),NONCE,request,true);
            fail("Expected protocol mismatch");
        } catch (NmpfException expected) {
            assertTrue(expected.getMessage().contains("protocol"));
        }
    }

    @Test public void rejectsPcpMapResponseWithWrongInternalPort() throws Exception {
        PortMappingRequest request=request(TransportProtocol.TCP);
        PcpClient client=new PcpClient(InetAddress.getByName("192.168.1.1"),1000);
        try {
            client.parse(pcpReply(6,25566,32000,3600),NONCE,request,true);
            fail("Expected internal-port mismatch");
        } catch (NmpfException expected) {
            assertTrue(expected.getMessage().contains("internal port"));
        }
    }

    @Test public void rejectsPcpSuccessWithZeroLeaseButAllowsDeleteResponse() throws Exception {
        PortMappingRequest request=request(TransportProtocol.TCP);
        PcpClient client=new PcpClient(InetAddress.getByName("192.168.1.1"),1000);
        try {
            client.parse(pcpReply(6,25565,32000,0),NONCE,request,true);
            fail("Expected an empty mapping to be rejected");
        } catch (NmpfException expected) {
            assertTrue(expected.getMessage().contains("empty mapping"));
        }
        assertEquals(0,client.parse(pcpReply(6,25565,32000,0),NONCE,request,false).getLifetimeSeconds());
    }

    @Test public void validatesNatPmpInternalPortAndLease() throws Exception {
        byte[] response=natPmpReply(25565,32000,3600);
        NatPmpClient.validate(response,1,25565,true);
        try {
            NatPmpClient.validate(natPmpReply(25566,32000,3600),1,25565,true);
            fail("Expected internal-port mismatch");
        } catch (NmpfException expected) {
            assertTrue(expected.getMessage().contains("internal port"));
        }
        try {
            NatPmpClient.validate(natPmpReply(25565,32000,0),1,25565,true);
            fail("Expected zero lease to be rejected");
        } catch (NmpfException expected) {
            assertTrue(expected.getMessage().contains("empty mapping"));
        }
        NatPmpClient.validate(natPmpReply(25565,32000,0),1,25565,false);
    }

    private static PortMappingRequest request(TransportProtocol protocol) {
        return PortMappingRequest.builder().internalPort(25565).externalPort(25565)
                .protocol(protocol).build();
    }

    private static byte[] pcpReply(int protocol,int internal,int external,long lifetime) {
        byte[] b=new byte[60];
        b[0]=2; b[1]=(byte)0x81;
        DatagramSupport.put32(b,4,lifetime);
        System.arraycopy(NONCE,0,b,24,12);
        b[36]=(byte)protocol;
        DatagramSupport.put16(b,40,internal);
        DatagramSupport.put16(b,42,external);
        b[54]=b[55]=(byte)255;
        b[56]=(byte)198; b[57]=51; b[58]=100; b[59]=8;
        return b;
    }

    private static byte[] natPmpReply(int internal,int external,long lifetime) {
        byte[] b=new byte[16];
        b[1]=(byte)129;
        DatagramSupport.put16(b,8,internal);
        DatagramSupport.put16(b,10,external);
        DatagramSupport.put32(b,12,lifetime);
        return b;
    }
    @Test public void pcpRenewalPacketUsesAssignedExternalAddressAndPort() throws Exception {
        PortMappingRequest original=request(TransportProtocol.TCP);
        PortMappingRequest renewal=original.withExternalPort(32000);
        InetAddress assigned=InetAddress.getByName("198.51.100.8");
        PcpClient client=new PcpClient(InetAddress.getByName("192.168.1.1"),1000);

        byte[] packet=client.packet(renewal,NONCE,3600,assigned);

        assertEquals(25565,DatagramSupport.u16(packet,40));
        assertEquals(32000,DatagramSupport.u16(packet,42));
        assertArrayEquals(new byte[] {0,0,0,0,0,0,0,0,0,0,(byte)255,(byte)255,
                (byte)198,51,100,8},java.util.Arrays.copyOfRange(packet,44,60));
    }

}
