package io.github.that1tg.nmpflib.internal;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Reads default routes because the JDK has no default-gateway API. */
final class DefaultGatewayResolver {
    private DefaultGatewayResolver() {}

    static List<GatewayRoute> discover(int timeout) {
        String os=System.getProperty("os.name","").toLowerCase(Locale.ENGLISH);
        List<GatewayRoute> routes=new ArrayList<GatewayRoute>();
        if (isWindows(os)) {
            routes.addAll(parseWindowsRoutes(run(new String[] {"route","PRINT","-4"},timeout)));
            routes.addAll(parseWindowsIPv6Routes(run(new String[] {"route","PRINT","-6"},timeout)));
        }
        else if (os.contains("mac") || os.contains("darwin")) {
            routes.addAll(parseMacRoute(run(new String[] {"route","-n","get","default"},timeout)));
            routes.addAll(parseMacRoute(run(new String[] {"route","-n","get","-inet6","default"},timeout)));
        } else if (os.contains("linux")) {
            routes.addAll(parseLinuxRoutes(run(new String[] {"ip","-4","route","show","default"},timeout)));
            routes.addAll(parseLinuxRoutes(run(new String[] {"ip","-6","route","show","default"},timeout)));
            boolean ipv4=false;
            for (GatewayRoute route:routes) if (route.gateway instanceof Inet4Address) {
                ipv4=true; break;
            }
            if (!ipv4) routes.addAll(parseProc(readProcRoutes()));
        }
        return unique(routes);
    }

    static boolean isWindows(String os) {
        return os!=null && os.startsWith("windows");
    }

    static GatewayRoute forGateway(InetAddress gateway) {
        try {
            InetAddress local=DatagramSupport.localAddress(gateway);
            NetworkInterface n=NetworkInterface.getByInetAddress(local);
            return new GatewayRoute(gateway,local,n == null ? null : n.getName());
        } catch (Exception e) {
            return new GatewayRoute(gateway,null,null);
        }
    }

    static List<GatewayRoute> parseLinuxRoutes(String output) {
        List<GatewayRoute> result=new ArrayList<GatewayRoute>();
        if (output==null) return result;
        for (String line:output.split("\\r?\\n")) {
            String[] p=line.trim().split("\\s+");
            if (p.length<3 || !"default".equals(p[0])) continue;
            String via=null,dev=null,src=null;
            for (int i=1;i<p.length-1;i++) {
                if ("via".equals(p[i])) via=p[++i];
                else if ("dev".equals(p[i])) dev=p[++i];
                else if ("src".equals(p[i])) src=p[++i];
            }
            if (via==null) continue;
            try {
                InetAddress gw=address(via,dev);
                result.add(new GatewayRoute(gw,src==null ? interfaceAddress(dev,gw) : InetAddress.getByName(src),dev));
            } catch (Exception ignored) {}
        }
        return result;
    }

    static List<GatewayRoute> parseWindowsRoutes(String output) {
        List<GatewayRoute> result=new ArrayList<GatewayRoute>();
        if (output==null) return result;
        for (String line:output.split("\\r?\\n")) {
            String[] p=line.trim().split("\\s+");
            if (p.length<5 || !"0.0.0.0".equals(p[0]) || !"0.0.0.0".equals(p[1])) continue;
            try {
                InetAddress gw=InetAddress.getByName(p[2]), local=InetAddress.getByName(p[3]);
                NetworkInterface n=NetworkInterface.getByInetAddress(local);
                result.add(new GatewayRoute(gw,local,n==null ? null : n.getName()));
            } catch (Exception ignored) {}
        }
        return result;
    }

    static List<GatewayRoute> parseWindowsIPv6Routes(String output) {
        List<GatewayRoute> result=new ArrayList<GatewayRoute>();
        if (output==null) return result;
        for (String line:output.split("\\r?\\n")) {
            String[] p=line.trim().split("\\s+");
            if (p.length<4 || !"::/0".equals(p[2])) continue;
            try {
                int index=Integer.parseInt(p[0]);
                InetAddress parsed=InetAddress.getByName(p[3]);
                if (!(parsed instanceof Inet6Address) || parsed.isAnyLocalAddress()
                        || parsed.isMulticastAddress()) continue;
                InetAddress gateway=Inet6Address.getByAddress(null,parsed.getAddress(),index);
                NetworkInterface network=NetworkInterface.getByIndex(index);
                InetAddress local=network==null ? null : interfaceAddress(network,gateway);
                result.add(new GatewayRoute(gateway,local,network==null ? Integer.toString(index) : network.getName()));
            } catch (Exception ignored) {}
        }
        return result;
    }

    static List<GatewayRoute> parseMacRoute(String output) {
        List<GatewayRoute> result=new ArrayList<GatewayRoute>();
        if (output==null) return result;
        String gw=null,dev=null;
        for (String line:output.split("\\r?\\n")) {
            String s=line.trim();
            if (s.startsWith("gateway:")) gw=s.substring(8).trim();
            else if (s.startsWith("interface:")) dev=s.substring(10).trim();
        }
        if (gw!=null) try {
            InetAddress address=address(gw,dev);
            result.add(new GatewayRoute(address,interfaceAddress(dev,address),dev));
        } catch (Exception ignored) {}
        return result;
    }

    private static List<GatewayRoute> parseProc(String output) {
        List<GatewayRoute> result=new ArrayList<GatewayRoute>();
        if (output==null) return result;
        String[] lines=output.split("\\r?\\n");
        for (int i=1;i<lines.length;i++) {
            String[] p=lines[i].trim().split("\\s+");
            if (p.length<8 || !"00000000".equals(p[1])) continue;
            try {
                if ((Long.parseLong(p[3],16)&1)==0 || p[2].length()!=8) continue;
                String h=p[2];
                InetAddress gw=InetAddress.getByAddress(new byte[] {
                    (byte)Integer.parseInt(h.substring(6,8),16),(byte)Integer.parseInt(h.substring(4,6),16),
                    (byte)Integer.parseInt(h.substring(2,4),16),(byte)Integer.parseInt(h.substring(0,2),16)});
                result.add(new GatewayRoute(gw,interfaceAddress(p[0],gw),p[0]));
            } catch (Exception ignored) {}
        }
        return result;
    }

    private static String readProcRoutes() {
        try {
            return new String(java.nio.file.Files.readAllBytes(
                    java.nio.file.Paths.get("/proc/net/route")),"US-ASCII");
        } catch (IOException e) { return ""; }
    }

    private static InetAddress address(String value,String device) throws Exception {
        InetAddress a=InetAddress.getByName(value);
        if (a instanceof Inet6Address && a.isLinkLocalAddress() && device!=null) {
            NetworkInterface n=NetworkInterface.getByName(device);
            if (n!=null) return Inet6Address.getByAddress(null,a.getAddress(),n);
        }
        return a;
    }

    private static InetAddress interfaceAddress(String device,InetAddress gateway) throws SocketException {
        if (device==null) return null;
        return interfaceAddress(NetworkInterface.getByName(device),gateway);
    }

    private static InetAddress interfaceAddress(NetworkInterface network,InetAddress gateway) throws SocketException {
        if (network==null) return null;
        InetAddress fallback=null;
        Enumeration<InetAddress> addresses=network.getInetAddresses();
        while (addresses.hasMoreElements()) {
            InetAddress a=addresses.nextElement();
            if (a.getClass()!=gateway.getClass()) continue;
            if (a.isLinkLocalAddress()==gateway.isLinkLocalAddress()) return a;
            fallback=a;
        }
        return fallback;
    }

    private static List<GatewayRoute> unique(List<GatewayRoute> routes) {
        Map<String,GatewayRoute> map=new LinkedHashMap<String,GatewayRoute>();
        for (GatewayRoute r:routes) {
            String key=r.gateway.getHostAddress()+"|"+(r.local==null ? "" : r.local.getHostAddress());
            map.putIfAbsent(key,r);
        }
        return new ArrayList<GatewayRoute>(map.values());
    }

    static String run(String[] command,int timeout) {
        Process p=null;
        File output=null;
        try {
            if (Thread.currentThread().isInterrupted()) return "";
            output=File.createTempFile("nmpf-route-", ".txt");
            p=new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(output).start();
            if (!p.waitFor(timeout,TimeUnit.MILLISECONDS)) {
                p.destroyForcibly();
                p.waitFor(250,TimeUnit.MILLISECONDS);
                return "";
            }
            if (output.length()>1048576L) return "";
            return new String(java.nio.file.Files.readAllBytes(output.toPath()),"UTF-8");
        } catch (InterruptedException e) {
            if (p!=null) {
                p.destroyForcibly();
                try { p.waitFor(250,TimeUnit.MILLISECONDS); }
                catch (InterruptedException ignored) {}
            }
            Thread.currentThread().interrupt();
            return "";
        } catch (Exception e) {
            if (p!=null) p.destroyForcibly();
            return "";
        } finally {
            if (output!=null && !output.delete()) output.deleteOnExit();
        }
    }

    static final class GatewayRoute {
        final InetAddress gateway,local;
        final String interfaceName;
        GatewayRoute(InetAddress gateway,InetAddress local,String name) {
            this.gateway=gateway; this.local=local; this.interfaceName=name;
        }
    }
}
