package io.github.maneetbal.nathole.internal;

import io.github.maneetbal.nathole.*;
import org.w3c.dom.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** UPnP IGD discovery and SOAP mapping operations. */
public final class UpnpIgdClient {
    private static final String GROUP = "239.255.255.250";
    private static final int SSDP_PORT = 1900;
    private static final String[] SEARCH_TARGETS = new String[] {
        "urn:schemas-upnp-org:device:InternetGatewayDevice:1",
        "urn:schemas-upnp-org:device:InternetGatewayDevice:2",
        "urn:schemas-upnp-org:service:WANIPConnection:1",
        "urn:schemas-upnp-org:service:WANIPConnection:2",
        "urn:schemas-upnp-org:service:WANPPPConnection:1"
    };
    private final int timeout;

    public UpnpIgdClient(int timeout) {
        this.timeout = timeout;
    }

    /**
     * Searches every usable IPv4 interface concurrently and returns each compatible
     * WANIPConnection/WANPPPConnection service discovered through SSDP.
     */
    public List<Service> discoverAll() throws NatHoleException {
        List<InetAddress> localAddresses = localAddresses();
        if (localAddresses.isEmpty()) {
            throw new NatHoleException("No usable IPv4 network interface is available for UPnP discovery");
        }

        ExecutorService executor = Executors.newFixedThreadPool(Math.min(8, localAddresses.size()));
        List<Future<List<Service>>> futures = new ArrayList<Future<List<Service>>>();
        try {
            for (final InetAddress local : localAddresses) {
                futures.add(executor.submit(new Callable<List<Service>>() {
                    public List<Service> call() {
                        return discoverOnInterface(local);
                    }
                }));
            }

            Map<String, Service> unique = new LinkedHashMap<String, Service>();
            for (Future<List<Service>> future : futures) {
                try {
                    List<Service> services = future.get(timeout * 2L + 750L, TimeUnit.MILLISECONDS);
                    for (Service service : services) {
                        String key = service.gatewayAddress.getHostAddress() + "|" +
                                service.localAddress.getHostAddress() + "|" + service.control;
                        if (!unique.containsKey(key)) {
                            unique.put(key, service);
                        }
                    }
                } catch (Exception ignored) {
                    future.cancel(true);
                }
            }
            if (unique.isEmpty()) {
                throw new NatHoleException("No compatible UPnP IGD responded to SSDP discovery");
            }
            return Collections.unmodifiableList(new ArrayList<Service>(unique.values()));
        } finally {
            executor.shutdownNow();
        }
    }

    public PortMappingResult map(PortMappingRequest request) throws NatHoleException {
        NatHoleException failure = null;
        for (Service service : discoverAll()) {
            try {
                return map(request, service);
            } catch (NatHoleException ex) {
                if (failure == null) {
                    failure = ex;
                } else {
                    failure.addSuppressed(ex);
                }
            }
        }
        throw new NatHoleException("No discovered UPnP gateway accepted the mapping", failure);
    }

    public void unmap(PortMappingRequest request, PortMappingResult mapping) throws NatHoleException {
        List<Service> services = discoverAll();
        NatHoleException failure = null;
        for (Service service : services) {
            if (mapping.getGatewayAddress() != null
                    && !mapping.getGatewayAddress().equals(service.gatewayAddress)) {
                continue;
            }
            try {
                unmap(request, mapping, service);
                return;
            } catch (NatHoleException ex) {
                failure = ex;
            }
        }
        if (failure != null) {
            throw failure;
        }
        throw new NatHoleException("Could not rediscover the UPnP gateway that owns this mapping");
    }

    PortMappingResult map(PortMappingRequest request, Service service) throws NatHoleException {
        String body = "<u:AddPortMapping xmlns:u=\"" + service.type + "\">"
                + tag("NewRemoteHost", "")
                + tag("NewExternalPort", request.getExternalPort())
                + tag("NewProtocol", request.getProtocol().name())
                + tag("NewInternalPort", request.getInternalPort())
                + tag("NewInternalClient", service.localAddress.getHostAddress())
                + tag("NewEnabled", 1)
                + tag("NewPortMappingDescription", escape(request.getDescription()))
                + tag("NewLeaseDuration", request.getLifetimeSeconds())
                + "</u:AddPortMapping>";
        soap(service, "AddPortMapping", body);

        InetAddress external = null;
        try {
            String response = soap(service, "GetExternalIPAddress",
                    "<u:GetExternalIPAddress xmlns:u=\"" + service.type
                            + "\"></u:GetExternalIPAddress>");
            Matcher matcher = Pattern.compile("<NewExternalIPAddress>(.*?)</NewExternalIPAddress>",
                    Pattern.DOTALL).matcher(response);
            if (matcher.find() && !matcher.group(1).trim().isEmpty()) {
                external = InetAddress.getByName(matcher.group(1).trim());
            }
        } catch (Exception ignored) {
            // Mapping succeeded; external-address lookup is supplementary.
        }
        return new PortMappingResult(MappingProtocol.UPNP_IGD, request.getInternalPort(),
                request.getExternalPort(), request.getLifetimeSeconds(), external, null, service.gatewayAddress);
    }

    private void unmap(PortMappingRequest request, PortMappingResult mapping, Service service)
            throws NatHoleException {
        String body = "<u:DeletePortMapping xmlns:u=\"" + service.type + "\">"
                + tag("NewRemoteHost", "")
                + tag("NewExternalPort", mapping.getExternalPort())
                + tag("NewProtocol", request.getProtocol().name())
                + "</u:DeletePortMapping>";
        soap(service, "DeletePortMapping", body);
    }

    private List<Service> discoverOnInterface(InetAddress local) {
        Map<String, Service> services = new LinkedHashMap<String, Service>();
        try (DatagramSocket socket = new DatagramSocket(new InetSocketAddress(local, 0))) {
            byte[] group = InetAddress.getByName(GROUP).getAddress();
            InetAddress multicast = InetAddress.getByAddress(group);
            int mx = Math.max(1, Math.min(2, timeout / 1000));
            for (String target : SEARCH_TARGETS) {
                String request = "M-SEARCH * HTTP/1.1\r\n"
                        + "HOST: " + GROUP + ":" + SSDP_PORT + "\r\n"
                        + "MAN: \"ssdp:discover\"\r\n"
                        + "MX: " + mx + "\r\n"
                        + "ST: " + target + "\r\n\r\n";
                byte[] bytes = request.getBytes(StandardCharsets.US_ASCII);
                socket.send(new DatagramPacket(bytes, bytes.length, multicast, SSDP_PORT));
            }

            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout);
            while (true) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0L) {
                    break;
                }
                socket.setSoTimeout((int) Math.max(1L,
                        Math.min(250L, TimeUnit.NANOSECONDS.toMillis(remaining))));
                byte[] buffer = new byte[4096];
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                } catch (SocketTimeoutException ignored) {
                    continue;
                }

                Map<String, String> headers = parseSearchResponse(packet);
                if (headers == null) {
                    continue;
                }
                String location = headers.get("location");
                String st = headers.get("st");
                String usn = headers.get("usn");
                if (location == null || usn == null || usn.trim().isEmpty() || !isGatewayTarget(st)
                        || expired(headers.get("cache-control"))) {
                    continue;
                }
                try {
                    URL url = new URL(location);
                    if (!"http".equalsIgnoreCase(url.getProtocol())
                            && !"https".equalsIgnoreCase(url.getProtocol())) {
                        continue;
                    }
                    String key = url.toExternalForm();
                    if (!services.containsKey(key)) {
                        Service service = description(url, local);
                        if (service != null) {
                            services.put(key, service);
                        }
                    }
                } catch (Exception ignored) {
                    // A bad response from one device must not prevent discovery of others.
                }
            }
        } catch (Exception ignored) {
            // An unavailable interface is isolated from other discovery providers/interfaces.
        }
        return new ArrayList<Service>(services.values());
    }

    private Service description(URL location, InetAddress local) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) location.openConnection();
        connection.setConnectTimeout(timeout);
        connection.setReadTimeout(timeout);
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            Document document = factory.newDocumentBuilder().parse(connection.getInputStream());

            URL base = location;
            String urlBase = child(document.getDocumentElement(), "URLBase");
            if (urlBase != null && !urlBase.trim().isEmpty()) {
                base = new URL(urlBase.trim());
            }

            NodeList nodes = document.getElementsByTagName("service");
            Service best = null;
            int bestScore = Integer.MIN_VALUE;
            for (int i = 0; i < nodes.getLength(); i++) {
                Element element = (Element) nodes.item(i);
                String type = child(element, "serviceType");
                if (!isMappingService(type)) {
                    continue;
                }
                String controlUrl = child(element, "controlURL");
                if (controlUrl == null || controlUrl.trim().isEmpty()) {
                    continue;
                }
                URL control = new URL(base, controlUrl.trim());
                int score = serviceScore(type);
                if (score > bestScore) {
                    NetworkInterface networkInterface = NetworkInterface.getByInetAddress(local);
                    best = new Service(location, control, type, InetAddress.getByName(location.getHost()),
                            local, networkInterface == null ? null : networkInterface.getName());
                    bestScore = score;
                }
            }
            return best;
        } finally {
            connection.disconnect();
        }
    }

    private String soap(Service service, String action, String body) throws NatHoleException {
        String envelope = "<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                + "<s:Body>" + body + "</s:Body></s:Envelope>";
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) service.control.openConnection();
            connection.setConnectTimeout(timeout);
            connection.setReadTimeout(timeout);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
            connection.setRequestProperty("SOAPAction", "\"" + service.type + "#" + action + "\"");
            byte[] bytes = envelope.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(bytes);
            }
            int status = connection.getResponseCode();
            InputStream input = status >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String response = new String(read(input), StandardCharsets.UTF_8);
            if (status >= 400) {
                throw new NatHoleException("UPnP " + action + " failed (HTTP " + status + "): " + response);
            }
            return response;
        } catch (NatHoleException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new NatHoleException("UPnP SOAP " + action + " failed", ex);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static List<InetAddress> localAddresses() throws NatHoleException {
        List<InetAddress> addresses = new ArrayList<InetAddress>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                try {
                    if (!networkInterface.isUp() || networkInterface.isLoopback()
                            || networkInterface.isPointToPoint()) {
                        continue;
                    }
                } catch (SocketException ex) {
                    continue;
                }
                Enumeration<InetAddress> local = networkInterface.getInetAddresses();
                while (local.hasMoreElements()) {
                    InetAddress address = local.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()
                            && !address.isAnyLocalAddress() && !address.isMulticastAddress()
                            && !addresses.contains(address)) {
                        addresses.add(address);
                    }
                }
            }
        } catch (SocketException ex) {
            throw new NatHoleException("Could not enumerate local network interfaces", ex);
        }
        return addresses;
    }

    private static Map<String, String> parseSearchResponse(DatagramPacket packet) {
        String text = new String(packet.getData(), packet.getOffset(), packet.getLength(),
                StandardCharsets.US_ASCII);
        String[] lines = text.split("\\r?\\n");
        if (lines.length == 0 || !(lines[0].startsWith("HTTP/1.1 200")
                || lines[0].startsWith("HTTP/1.0 200"))) {
            return null;
        }
        Map<String, String> headers = new HashMap<String, String>();
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String name = lines[i].substring(0, colon).trim().toLowerCase(Locale.ENGLISH);
            String value = lines[i].substring(colon + 1).trim();
            if (!headers.containsKey(name)) {
                headers.put(name, value);
            }
        }
        return headers;
    }

    private static boolean expired(String cacheControl) {
        if (cacheControl == null) {
            return false;
        }
        Matcher matcher = Pattern.compile("(?i)max-age\\s*=\\s*(\\d+)").matcher(cacheControl);
        return matcher.find() && "0".equals(matcher.group(1));
    }

    private static boolean isGatewayTarget(String target) {
        if (target == null) {
            return false;
        }
        String lower = target.toLowerCase(Locale.ENGLISH);
        return lower.startsWith("urn:schemas-upnp-org:device:internetgatewaydevice:")
                || lower.startsWith("urn:schemas-upnp-org:service:wanipconnection:")
                || lower.startsWith("urn:schemas-upnp-org:service:wanpppconnection:");
    }

    private static boolean isMappingService(String type) {
        return type != null && (type.startsWith("urn:schemas-upnp-org:service:WANIPConnection:")
                || type.startsWith("urn:schemas-upnp-org:service:WANPPPConnection:"));
    }

    private static int serviceScore(String type) {
        int score = type.startsWith("urn:schemas-upnp-org:service:WANIPConnection:") ? 1000 : 0;
        Matcher matcher = Pattern.compile(":(\\d+)$").matcher(type);
        if (matcher.find()) {
            score += Integer.parseInt(matcher.group(1));
        }
        return score;
    }

    private static String child(Element element, String name) {
        NodeList nodes = element.getElementsByTagName(name);
        return nodes.getLength() == 0 ? null : nodes.item(0).getTextContent().trim();
    }

    private static String tag(String name, Object value) {
        return "<" + name + ">" + value + "</" + name + ">";
    }

    private static String escape(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static byte[] read(InputStream input) throws IOException {
        if (input == null) {
            return new byte[0];
        }
        try (InputStream in = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    static final class Service {
        final URL location;
        final URL control;
        final String type;
        final InetAddress gatewayAddress;
        final InetAddress localAddress;
        final String interfaceName;

        Service(URL location, URL control, String type, InetAddress gatewayAddress,
                InetAddress localAddress, String interfaceName) {
            this.location = location;
            this.control = control;
            this.type = type;
            this.gatewayAddress = gatewayAddress;
            this.localAddress = localAddress;
            this.interfaceName = interfaceName;
        }
    }
}
