package io.github.that1tg.nmpflib;

import org.junit.Test;
import static org.junit.Assert.*;

public class PortMappingRequestTest {
    @Test public void defaults() {
        PortMappingRequest r=PortMappingRequest.builder().internalPort(25565).externalPort(25565).build();
        assertEquals(TransportProtocol.TCP,r.getProtocol());
        assertEquals(3600,r.getLifetimeSeconds());
        assertEquals("NMPF",r.getDescription());
    }
    @Test public void compactFactoryUsesOneHourDefault() {
        PortMappingRequest request=PortMappingRequest.of(25565,25565,TransportProtocol.TCP,"NMPF");
        assertEquals(25565,request.getInternalPort());
        assertEquals(25565,request.getExternalPort());
        assertEquals(TransportProtocol.TCP,request.getProtocol());
        assertEquals(3600,request.getLifetimeSeconds());
        assertEquals("NMPF",request.getDescription());
    }
    @Test public void supportsUdp() {
        assertEquals(TransportProtocol.UDP,PortMappingRequest.builder().internalPort(19132)
                .externalPort(19132).protocol(TransportProtocol.UDP).build().getProtocol());
    }
    @Test(expected=IllegalArgumentException.class) public void factoryRejectsBadPort() {
        PortMappingRequest.of(0,80,TransportProtocol.TCP,"NMPF");
    }
    @Test(expected=IllegalArgumentException.class) public void factoryRejectsBadDescription() {
        PortMappingRequest.of(80,80,TransportProtocol.TCP," ");
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsBadPort() {
        PortMappingRequest.builder().internalPort(0).externalPort(80).build();
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsBadLease() {
        PortMappingRequest.builder().internalPort(80).externalPort(80).lifetimeSeconds(0).build();
    }
}
