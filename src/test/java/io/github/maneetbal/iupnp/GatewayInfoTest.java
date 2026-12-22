package io.github.maneetbal.iupnp;

import java.net.InetAddress;
import java.util.EnumSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class GatewayInfoTest {
    @Test public void copiesAndProtectsProtocols() throws Exception {
        Set<MappingProtocol> p=EnumSet.of(MappingProtocol.UPNP_IGD,MappingProtocol.NAT_PMP);
        GatewayInfo g=new GatewayInfo(InetAddress.getByName("192.168.1.1"),
                InetAddress.getByName("192.168.1.20"),"eth0",p,null);
        p.clear();
        assertTrue(g.supports(MappingProtocol.UPNP_IGD));
        assertTrue(g.supports(MappingProtocol.NAT_PMP));
        try { g.getSupportedProtocols().clear(); fail("Expected immutable set"); }
        catch (UnsupportedOperationException expected) {}
    }
}
