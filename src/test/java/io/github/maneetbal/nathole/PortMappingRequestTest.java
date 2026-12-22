package io.github.maneetbal.nathole;
import org.junit.Test;
import static org.junit.Assert.*;

public class PortMappingRequestTest {
    @Test public void defaultsToTcpAndOneHourLease() {
        PortMappingRequest r=PortMappingRequest.builder().internalPort(25565).externalPort(25565).build();
        assertEquals(TransportProtocol.TCP,r.getProtocol());
        assertEquals(3600,r.getLifetimeSeconds());
    }
    @Test public void supportsUdp() {
        PortMappingRequest r=PortMappingRequest.builder().internalPort(19132).externalPort(19132).protocol(TransportProtocol.UDP).build();
        assertEquals(TransportProtocol.UDP,r.getProtocol());
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsInvalidPort() {
        PortMappingRequest.builder().internalPort(0).externalPort(80).build();
    }
    @Test(expected=IllegalArgumentException.class) public void rejectsZeroLease() {
        PortMappingRequest.builder().internalPort(80).externalPort(80).lifetimeSeconds(0).build();
    }
}
