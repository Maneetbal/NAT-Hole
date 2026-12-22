package io.github.maneetbal.iupnp.internal;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DefaultGatewayResolverTest {
    @Test public void parsesLinuxV4() {
        List<DefaultGatewayResolver.GatewayRoute> r=DefaultGatewayResolver.parseLinuxRoutes(
                "default via 192.168.1.254 dev eth0 proto dhcp src 192.168.1.20 metric 100\n");
        assertEquals(1,r.size());
        assertEquals("192.168.1.254",r.get(0).gateway.getHostAddress());
        assertEquals("192.168.1.20",r.get(0).local.getHostAddress());
        assertEquals("eth0",r.get(0).interfaceName);
    }
    @Test public void parsesLinuxV6() {
        List<DefaultGatewayResolver.GatewayRoute> r=DefaultGatewayResolver.parseLinuxRoutes(
                "default via 2001:db8::1 dev eth0 proto ra metric 100\n");
        assertEquals(1,r.size());
        assertEquals("2001:db8:0:0:0:0:0:1",r.get(0).gateway.getHostAddress());
    }
    @Test public void parsesWindows() {
        List<DefaultGatewayResolver.GatewayRoute> r=DefaultGatewayResolver.parseWindowsRoutes(
                "Network Destination Netmask Gateway Interface Metric\n"
                +"0.0.0.0 0.0.0.0 192.168.1.254 192.168.1.20 25\n");
        assertEquals(1,r.size());
        assertEquals("192.168.1.254",r.get(0).gateway.getHostAddress());
        assertEquals("192.168.1.20",r.get(0).local.getHostAddress());
    }
    @Test public void parsesMac() {
        List<DefaultGatewayResolver.GatewayRoute> r=DefaultGatewayResolver.parseMacRoute(
                "   gateway: 192.168.1.254\n   interface: en0\n");
        assertEquals(1,r.size());
        assertEquals("192.168.1.254",r.get(0).gateway.getHostAddress());
        assertEquals("en0",r.get(0).interfaceName);
    }
}
