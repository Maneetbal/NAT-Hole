package io.github.maneetbal.nathole.internal;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class DefaultGatewayResolverTest {
    @Test
    public void parsesLinuxIpv4DefaultRoute() {
        List<DefaultGatewayResolver.GatewayRoute> routes =
                DefaultGatewayResolver.parseLinuxRoutes(
                        "default via 192.168.1.254 dev eth0 proto dhcp src 192.168.1.20 metric 100\n");
        assertEquals(1, routes.size());
        assertEquals("192.168.1.254", routes.get(0).gateway.getHostAddress());
        assertEquals("192.168.1.20", routes.get(0).local.getHostAddress());
        assertEquals("eth0", routes.get(0).interfaceName);
    }

    @Test
    public void parsesLinuxIpv6DefaultRoute() {
        List<DefaultGatewayResolver.GatewayRoute> routes =
                DefaultGatewayResolver.parseLinuxRoutes(
                        "default via 2001:db8::1 dev eth0 proto ra metric 100\n");
        assertEquals(1, routes.size());
        assertEquals("2001:db8:0:0:0:0:0:1", routes.get(0).gateway.getHostAddress());
        assertEquals("eth0", routes.get(0).interfaceName);
    }

    @Test
    public void parsesWindowsIpv4DefaultRoute() {
        List<DefaultGatewayResolver.GatewayRoute> routes =
                DefaultGatewayResolver.parseWindowsRoutes(
                        "Network Destination Netmask Gateway Interface Metric\n"
                        + "0.0.0.0 0.0.0.0 192.168.1.254 192.168.1.20 25\n");
        assertEquals(1, routes.size());
        assertEquals("192.168.1.254", routes.get(0).gateway.getHostAddress());
        assertEquals("192.168.1.20", routes.get(0).local.getHostAddress());
    }

    @Test
    public void parsesMacDefaultRoute() {
        List<DefaultGatewayResolver.GatewayRoute> routes =
                DefaultGatewayResolver.parseMacRoute(
                        "   gateway: 192.168.1.254\n   interface: en0\n");
        assertEquals(1, routes.size());
        assertEquals("192.168.1.254", routes.get(0).gateway.getHostAddress());
        assertEquals("en0", routes.get(0).interfaceName);
    }
}
