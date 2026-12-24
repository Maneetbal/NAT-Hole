package io.github.that1tg.nmpflib;

import java.net.InetAddress;
import org.junit.Test;
import static org.junit.Assert.*;

public class PortMappingResultTest {
    @Test public void legacyConstructorLeavesOptionalUpnpEndpointEmpty() throws Exception {
        PortMappingResult result=new PortMappingResult(MappingProtocol.PCP,25565,25565,3600,
                null,new byte[12],InetAddress.getByName("192.168.1.1"));
        assertNull(result.getUpnpControlUrl());
        assertNull(result.getUpnpServiceType());
    }

    @Test public void retainsUpnpCleanupEndpoint() throws Exception {
        InetAddress gateway=InetAddress.getByName("192.168.1.1");
        PortMappingResult result=new PortMappingResult(MappingProtocol.UPNP_IGD,25565,32000,3600,
                null,null,gateway,"http://192.168.1.1:5000/control",
                "urn:schemas-upnp-org:service:WANIPConnection:1");
        assertEquals("http://192.168.1.1:5000/control",result.getUpnpControlUrl());
        assertEquals("urn:schemas-upnp-org:service:WANIPConnection:1",result.getUpnpServiceType());
    }

    @Test(expected=IllegalArgumentException.class)
    public void rejectsPartialUpnpEndpoint() throws Exception {
        new PortMappingResult(MappingProtocol.UPNP_IGD,25565,32000,3600,null,null,
                InetAddress.getByName("192.168.1.1"),"http://192.168.1.1/control",null);
    }
}
