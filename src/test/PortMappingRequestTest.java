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
    @Test public void withExternalPortKeepsTheRestOfTheRequest() {
        PortMappingRequest original=PortMappingRequest.builder().internalPort(25565).externalPort(25565)
                .lifetimeSeconds(1800).protocol(TransportProtocol.UDP).description("NMPF renewal").build();
        PortMappingRequest renewal=original.withExternalPort(32000);
        assertEquals(25565,renewal.getInternalPort());
        assertEquals(32000,renewal.getExternalPort());
        assertEquals(1800,renewal.getLifetimeSeconds());
        assertEquals(TransportProtocol.UDP,renewal.getProtocol());
        assertEquals("NMPF renewal",renewal.getDescription());
        assertEquals(25565,original.getExternalPort());
    }

    @Test(expected=IllegalArgumentException.class) public void withExternalPortRejectsInvalidPort() {
        PortMappingRequest.of(25565,TransportProtocol.TCP,"NMPF").withExternalPort(0);
    }

}
