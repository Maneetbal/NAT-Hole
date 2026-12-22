package io.github.maneetbal.nathole.internal;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Resolves default gateways using the host routing table (Java has no default-gateway API). */
final class DefaultGatewayResolver {
    private DefaultGatewayResolver() { }

    static List<GatewayRoute> discover(int timeoutMillis) {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ENGLISH);
        List<GatewayRoute> routes = new ArrayList<GatewayRoute>();
        if (os.contains("win")) {
            routes.addAll(parseWindowsRoutes(command(new String[] { "route", "PRINT", "-4" }, timeoutMillis)));
        } else if (os.contains("mac") || os.contains("darwin")) {
            routes.addAll(parseMacRoute(command(new String[] { "route", "-n", "get", "default" }, timeoutMillis)));
            routes.addAll(parseMacRoute(command(
                    new String[] { "route", "-n", "get", "-inet6", "default" }, timeoutMillis)));
        } else if (os.contains("linux")) {
            routes.addAll(parseLinuxRoutes(command(
                    new String[] { "ip", "-4", "route", "show", "default" }, timeoutMillis)));
            routes.addAll(parseLinuxRoutes(command(
                    new String[] { "ip", "-6", "route", "show", "default" }, timeoutMillis)));
            boolean hasIpv4 = false;
            for (GatewayRoute route : routes) {
                if (route.gateway instanceof Inet4Address) {
                    hasIpv4 = true;
                    break;
                }
            }
            if (!hasIpv4) {
                routes.addAll(parseProcIpv4Routes(readProcRoutes()));
            }
        }
        return unique(routes);
    }

    static GatewayRoute forGateway(InetAddress gateway, int timeoutMillis) {
        if (gateway == null) {
            return null;
        }
        InetAddress local = null;
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.connect(gateway, 5351);
            local = socket.getLocalAddress();
            if (local != null && local.isAnyLocalAddress()) {
                local = null;
            }
        } catch (Exception ignored) {
            // The address may still be probed even if the local source address is unavailable.
        }
        NetworkInterface networkInterface = local == null ? null : findInterface(local);
        return new GatewayRoute(gateway, local,
                networkInterface == null ? null : networkInterface.getName());
    }

    static List<GatewayRoute> parseLinuxRoutes(String output) {
        List<GatewayRoute> routes = new ArrayList<GatewayRoute>();
        if (output == null) {
            return routes;
        }
        for (String line : output.split("\\r?\\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 3 || !"default".equals(parts[0])) {
                continue;
            }
            String gatewayText = null;
            String device = null;
            String sourceText = null;
            for (int i = 1; i < parts.length; i++) {
                if ("via".equals(parts[i]) && i + 1 < parts.length) {
                    gatewayText = parts[++i];
                } else if ("dev".equals(parts[i]) && i + 1 < parts.length) {
                    device = parts[++i];
                } else if ("src".equals(parts[i]) && i + 1 < parts.length) {
                    sourceText = parts[++i];
                }
            }
            if (gatewayText == null) {
                continue;
            }
            try {
                InetAddress gateway = parseAddress(gatewayText, device);
                InetAddress local = sourceText == null ? interfaceAddress(device, gateway)
                        : InetAddress.getByName(sourceText);
                routes.add(new GatewayRoute(gateway, local, device));
            } catch (Exception ignored) {
                // Ignore malformed or transient route entries and continue with other interfaces.
            }
        }
        return routes;
    }

    static List<GatewayRoute> parseWindowsRoutes(String output) {
        List<GatewayRoute> routes = new ArrayList<GatewayRoute>();
        if (output == null) {
            return routes;
        }
        for (String line : output.split("\\r?\\n")) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 5 || !"0.0.0.0".equals(parts[0]) || !"0.0.0.0".equals(parts[1])) {
                continue;
            }
            try {
                InetAddress gateway = InetAddress.getByName(parts[2]);
                InetAddress local = InetAddress.getByName(parts[3]);
                NetworkInterface networkInterface = findInterface(local);
                routes.add(new GatewayRoute(gateway, local,
                        networkInterface == null ? null : networkInterface.getName()));
            } catch (Exception ignored) {
                // Ignore non-address rows and continue.
            }
        }
        return routes;
    }

    static List<GatewayRoute> parseMacRoute(String output) {
        List<GatewayRoute> routes = new ArrayList<GatewayRoute>();
        if (output == null) {
            return routes;
        }
        String gatewayText = null;
        String device = null;
        for (String line : output.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("gateway:")) {
                gatewayText = trimmed.substring("gateway:".length()).trim();
            } else if (trimmed.startsWith("interface:")) {
                device = trimmed.substring("interface:".length()).trim();
            }
        }
        if (gatewayText != null) {
            try {
                InetAddress gateway = parseAddress(gatewayText, device);
                routes.add(new GatewayRoute(gateway, interfaceAddress(device, gateway), device));
            } catch (Exception ignored) {
                // No usable default route.
            }
        }
        return routes;
    }

    private static List<GatewayRoute> parseProcIpv4Routes(String output) {
        List<GatewayRoute> routes = new ArrayList<GatewayRoute>();
        if (output == null) {
            return routes;
        }
        String[] lines = output.split("\\r?\\n");
        for (int i = 1; i < lines.length; i++) {
            String[] parts = lines[i].trim().split("\\s+");
            if (parts.length < 8 || !"00000000".equals(parts[1])) {
                continue;
            }
            try {
                long flags = Long.parseLong(parts[3], 16);
                if ((flags & 1L) == 0L) {
                    continue;
                }
                String hex = parts[2];
                if (hex.length() != 8) {
                    continue;
                }
                byte[] address = new byte[] {
                    (byte) Integer.parseInt(hex.substring(6, 8), 16),
                    (byte) Integer.parseInt(hex.substring(4, 6), 16),
                    (byte) Integer.parseInt(hex.substring(2, 4), 16),
                    (byte) Integer.parseInt(hex.substring(0, 2), 16)
                };
                InetAddress gateway = InetAddress.getByAddress(address);
                String device = parts[0];
                routes.add(new GatewayRoute(gateway, interfaceAddress(device, gateway), device));
            } catch (Exception ignored) {
                // Ignore malformed route entries.
            }
        }
        return routes;
    }

    private static String readProcRoutes() {
        try (FileInputStream input = new FileInputStream("/proc/net/route");
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                output.write(buffer, 0, count);
            }
            return new String(output.toByteArray(), "US-ASCII");
        } catch (IOException ignored) {
            return "";
        }
    }

    private static InetAddress parseAddress(String text, String device) throws Exception {
        InetAddress address = InetAddress.getByName(text);
        if (address instanceof Inet6Address && address.isLinkLocalAddress() && device != null) {
            NetworkInterface networkInterface = NetworkInterface.getByName(device);
            if (networkInterface != null) {
                return Inet6Address.getByAddress(null, address.getAddress(), networkInterface);
            }
        }
        return address;
    }

    private static InetAddress interfaceAddress(String device, InetAddress gateway) throws SocketException {
        if (device == null) {
            return null;
        }
        NetworkInterface networkInterface = NetworkInterface.getByName(device);
        if (networkInterface == null) {
            return null;
        }
        InetAddress fallback = null;
        Enumeration<InetAddress> addresses = networkInterface.getInetAddresses();
        while (addresses.hasMoreElements()) {
            InetAddress address = addresses.nextElement();
            if ((gateway instanceof Inet4Address && address instanceof Inet4Address)
                    || (gateway instanceof Inet6Address && address instanceof Inet6Address)) {
                if (gateway.isLinkLocalAddress() == address.isLinkLocalAddress()) {
                    return address;
                }
                fallback = address;
            }
        }
        return fallback;
    }

    private static NetworkInterface findInterface(InetAddress address) {
        try {
            return NetworkInterface.getByInetAddress(address);
        } catch (SocketException ignored) {
            return null;
        }
    }

    private static List<GatewayRoute> unique(List<GatewayRoute> routes) {
        Map<String, GatewayRoute> unique = new LinkedHashMap<String, GatewayRoute>();
        for (GatewayRoute route : routes) {
            if (route.gateway == null) {
                continue;
            }
            String key = route.gateway.getHostAddress() + "|"
                    + (route.local == null ? "" : route.local.getHostAddress());
            if (!unique.containsKey(key)) {
                unique.put(key, route);
            }
        }
        return new ArrayList<GatewayRoute>(unique.values());
    }

    private static String command(String[] command, int timeoutMillis) {
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            if (!process.waitFor(Math.max(100, timeoutMillis), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                return "";
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (java.io.InputStream input = process.getInputStream()) {
                byte[] buffer = new byte[1024];
                int count;
                while ((count = input.read(buffer)) >= 0) {
                    output.write(buffer, 0, count);
                }
            }
            return new String(output.toByteArray(), "UTF-8");
        } catch (Exception ignored) {
            if (process != null) {
                process.destroyForcibly();
            }
            return "";
        }
    }

    static final class GatewayRoute {
        final InetAddress gateway;
        final InetAddress local;
        final String interfaceName;

        GatewayRoute(InetAddress gateway, InetAddress local, String interfaceName) {
            this.gateway = gateway;
            this.local = local;
            this.interfaceName = interfaceName;
        }
    }
}
