package io.github.maneetbal.iupnp;

import org.junit.Test;
import static org.junit.Assert.*;

public class PortMappingRequestTest {
    @Test public void defaults() {
        PortMappingRequest r=PortMappingRequest.builder().internalPort(25565).externalPort(25565).build();
        assertEquals(TransportProtocol.TCP,r.getProtocol());
        assertEquals(3600,r.getLifetimeSeconds());
        assertEquals("iUPnP",r.getDescription());
    }
    @Test public void supportsUdp() {
        assertEquals(TransportProtocol.UDP,PortMappingRequest.builder().internalPort(19132)
                .externalPort(19132).protocol(TransportProtocol.UDP).build().getProtocol());
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsBadPort() {
        PortMappingRequest.builder().internalPort(0).externalPort(80).build();
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsBadLease() {
        PortMappingRequest.builder().internalPort(80).externalPort(80).lifetimeSeconds(0).build();
    }
}
