package io.github.maneetbal.nathole;

import java.net.InetAddress;
import java.util.EnumSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class GatewayInfoTest {
    @Test
    public void supportedProtocolsAreDefensivelyCopiedAndReadOnly() throws Exception {
        Set<MappingProtocol> protocols = EnumSet.of(MappingProtocol.UPNP_IGD, MappingProtocol.NAT_PMP);
        GatewayInfo info = new GatewayInfo(InetAddress.getByName("192.168.1.1"),
                InetAddress.getByName("192.168.1.20"), "eth0", protocols, null);
        protocols.clear();
        assertTrue(info.supports(MappingProtocol.UPNP_IGD));
        assertTrue(info.supports(MappingProtocol.NAT_PMP));
        try {
            info.getSupportedProtocols().clear();
            fail("supported protocol set should be immutable");
        } catch (UnsupportedOperationException expected) {
            // Expected.
        }
    }
}
