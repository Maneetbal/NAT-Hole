package io.github.that1tg.nmpflib.internal;

import java.util.List;
import java.io.File;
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
    @Test public void drainsLargeProcessOutputWithoutDeadlocking() throws Exception {
        String executable=System.getProperty("java.home")+File.separator+"bin"+File.separator
                +(System.getProperty("os.name","").toLowerCase(java.util.Locale.ENGLISH).contains("win")
                ? "java.exe" : "java");
        String classpath=System.getProperty("surefire.test.class.path",System.getProperty("java.class.path"));
        String output=DefaultGatewayResolver.run(new String[] {
                executable,"-cp",classpath,OutputFixture.class.getName()
        },15000);
        assertEquals(1024*1024,output.length());
    }

    public static final class OutputFixture {
        public static void main(String[] args) throws Exception {
            byte[] block=new byte[8192];
            java.util.Arrays.fill(block,(byte)'x');
            for (int i=0;i<128;i++) System.out.write(block);
            System.out.flush();
        }
    }
    @Test public void distinguishesDarwinFromWindows() {
        assertTrue(DefaultGatewayResolver.isWindows("windows 11"));
        assertTrue(DefaultGatewayResolver.isWindows("windows server 2022"));
        assertFalse(DefaultGatewayResolver.isWindows("darwin"));
        assertFalse(DefaultGatewayResolver.isWindows("mac os x"));
    }

    @Test public void parsesWindowsIPv6DefaultRouteWithInterfaceScope() {
        List<DefaultGatewayResolver.GatewayRoute> routes=DefaultGatewayResolver.parseWindowsIPv6Routes(
                "IPv6 Route Table\\nActive Routes:\\n"
                +" If Metric Network Destination      Gateway\\n"
                +" 12    25 ::/0                     fe80::1\\n");
        assertEquals(1,routes.size());
        assertTrue(routes.get(0).gateway instanceof java.net.Inet6Address);
        assertEquals(12,((java.net.Inet6Address)routes.get(0).gateway).getScopeId());
        assertEquals("fe80:0:0:0:0:0:0:1",routes.get(0).gateway.getHostAddress().split("%")[0]);
    }

}
