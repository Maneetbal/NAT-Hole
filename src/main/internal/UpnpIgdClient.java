package io.github.that1tg.nmpflib.internal;

import io.github.that1tg.nmpflib.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** Dependency-free UPnP IGD discovery and SOAP mapping client. */
public final class UpnpIgdClient {
    private static final String GROUP="239.255.255.250";
    private static final int PORT=1900;
    private static final String[] TARGETS={
        "urn:schemas-upnp-org:device:InternetGatewayDevice:1",
        "urn:schemas-upnp-org:device:InternetGatewayDevice:2",
        "urn:schemas-upnp-org:service:WANIPConnection:1",
        "urn:schemas-upnp-org:service:WANIPConnection:2",
        "urn:schemas-upnp-org:service:WANPPPConnection:1"
    };
    private final int timeout;
    public UpnpIgdClient(int timeout) { this.timeout=timeout; }

    List<Service> discoverAll() throws NmpfException {
        List<InetAddress> locals=localAddresses();
        if (locals.isEmpty()) throw new NmpfException("No usable IPv4 interface for UPnP discovery");
        ExecutorService pool=Executors.newFixedThreadPool(Math.min(8,locals.size()));
        List<Future<List<Service>>> futures=new ArrayList<Future<List<Service>>>();
        try {
            for (final InetAddress local:locals) futures.add(pool.submit(() -> discoverOn(local)));
            Map<String,Service> found=new LinkedHashMap<String,Service>();
            for (Future<List<Service>> f:futures) try {
                for (Service s:f.get(timeout*2L+750,TimeUnit.MILLISECONDS))
                    found.put(s.gatewayAddress.getHostAddress()+"|"+s.localAddress+"|"+s.control,s);
            } catch (Exception e) { f.cancel(true); }
            if (found.isEmpty()) throw new NmpfException("No compatible UPnP IGD responded to SSDP discovery");
            return Collections.unmodifiableList(new ArrayList<Service>(found.values()));
        } finally { pool.shutdownNow(); }
    }

    public PortMappingResult map(PortMappingRequest r) throws NmpfException {
        return map(r,(InetAddress)null);
    }

    /** Renews a mapping through its original UPnP gateway when one is known. */
    public PortMappingResult map(PortMappingRequest r,InetAddress preferredGateway) throws NmpfException {
        NmpfException failure=null;
        for (Service s:discoverAll()) {
            if (preferredGateway!=null && !preferredGateway.equals(s.gatewayAddress)) continue;
            try { return map(r,s); }
            catch (NmpfException e) { if (failure==null) failure=e; else failure.addSuppressed(e); }
        }
        throw new NmpfException("No discovered UPnP gateway accepted the mapping",failure);
    }

    public void unmap(PortMappingRequest r,PortMappingResult m) throws NmpfException {
        NmpfException failure=null;
        for (Service s:discoverAll()) {
            if (m.getGatewayAddress()!=null && !m.getGatewayAddress().equals(s.gatewayAddress)) continue;
            try { soap(s,"DeletePortMapping",mappingBody(r,m.getExternalPort(),false,s)); return; }
            catch (NmpfException e) { failure=e; }
        }
        throw new NmpfException("Could not rediscover the UPnP gateway that owns this mapping",failure);
    }

    private PortMappingResult map(PortMappingRequest r,Service s) throws NmpfException {
        soap(s,"AddPortMapping",mappingBody(r,r.getExternalPort(),true,s));
        InetAddress external=null;
        try {
            String ip=between(soap(s,"GetExternalIPAddress",
                    "<u:GetExternalIPAddress xmlns:u=\""+s.type+"\"></u:GetExternalIPAddress>"),
                    "<NewExternalIPAddress>","</NewExternalIPAddress>");
            if (ip!=null && !ip.trim().isEmpty()) external=InetAddress.getByName(ip.trim());
        } catch (Exception ignored) {}
        return new PortMappingResult(MappingProtocol.UPNP_IGD,r.getInternalPort(),r.getExternalPort(),
                r.getLifetimeSeconds(),external,null,s.gatewayAddress);
    }

    private static String mappingBody(PortMappingRequest r,int externalPort,boolean add,Service s) {
        String action=add ? "AddPortMapping" : "DeletePortMapping";
        String body="<u:"+action+" xmlns:u=\""+s.type+"\">"
                +tag("NewRemoteHost","")+tag("NewExternalPort",externalPort)
                +tag("NewProtocol",r.getProtocol().name());
        if (add) body+=tag("NewInternalPort",r.getInternalPort())
                +tag("NewInternalClient",s.localAddress.getHostAddress())+tag("NewEnabled",1)
                +tag("NewPortMappingDescription",escape(r.getDescription()))
                +tag("NewLeaseDuration",r.getLifetimeSeconds());
        return body+"</u:"+action+">";
    }

    private List<Service> discoverOn(InetAddress local) {
        Map<String,Service> found=new LinkedHashMap<String,Service>();
        try (DatagramSocket socket=new DatagramSocket(new InetSocketAddress(local,0))) {
            InetAddress multicast=InetAddress.getByName(GROUP);
            int mx=Math.max(1,Math.min(2,timeout/1000));
            for (String target:TARGETS) {
                byte[] data=("M-SEARCH * HTTP/1.1\r\nHOST: "+GROUP+":"+PORT
                        +"\r\nMAN: \"ssdp:discover\"\r\nMX: "+mx+"\r\nST: "+target+"\r\n\r\n")
                        .getBytes(StandardCharsets.US_ASCII);
                socket.send(new DatagramPacket(data,data.length,multicast,PORT));
            }
            long end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeout);
            while (true) {
                long remaining=end-System.nanoTime();
                if (remaining<=0) break;
                socket.setSoTimeout((int)Math.max(1,Math.min(250,TimeUnit.NANOSECONDS.toMillis(remaining))));
                byte[] data=new byte[4096];
                DatagramPacket packet=new DatagramPacket(data,data.length);
                try { socket.receive(packet); } catch (SocketTimeoutException e) { continue; }
                Map<String,String> headers=headers(packet);
                if (headers==null || !headers.containsKey("usn") || !gatewayTarget(headers.get("st"))
                        || "0".equals(maxAge(headers.get("cache-control")))) continue;
                try {
                    URL location=new URL(headers.get("location"));
                    if (!("http".equalsIgnoreCase(location.getProtocol())
                            || "https".equalsIgnoreCase(location.getProtocol()))) continue;
                    Service s=description(location,packet.getAddress(),local);
                    if (s!=null) found.put(s.gatewayAddress+"|"+s.control,s);
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return new ArrayList<Service>(found.values());
    }

    private Service description(URL location,InetAddress gateway,InetAddress local) throws Exception {
        HttpURLConnection c=(HttpURLConnection)location.openConnection();
        c.setConnectTimeout(timeout); c.setReadTimeout(timeout);
        try {
            DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            f.setFeature("http://xml.org/sax/features/external-general-entities",false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
            f.setXIncludeAware(false); f.setExpandEntityReferences(false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,"");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
            Document d=f.newDocumentBuilder().parse(c.getInputStream());
            String base=child(d.getDocumentElement(),"URLBase");
            URL root=base==null || base.trim().isEmpty() ? location : new URL(base.trim());
            NodeList services=d.getElementsByTagName("service");
            Service best=null; int score=-1;
            NetworkInterface ni=NetworkInterface.getByInetAddress(local);
            for (int i=0;i<services.getLength();i++) {
                Element e=(Element)services.item(i);
                String type=child(e,"serviceType"), control=child(e,"controlURL");
                if (!mappingService(type) || control==null || control.isEmpty()) continue;
                int rank=score(type);
                if (rank>score) {
                    best=new Service(new URL(root,control),type,gateway,local,ni==null ? null : ni.getName());
                    score=rank;
                }
            }
            return best;
        } finally { c.disconnect(); }
    }

    private String soap(Service s,String action,String body) throws NmpfException {
        String xml="<?xml version=\"1.0\" encoding=\"utf-8\"?>"
                +"<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                +"s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"
                +body+"</s:Body></s:Envelope>";
        HttpURLConnection c=null;
        try {
            c=(HttpURLConnection)s.control.openConnection();
            c.setConnectTimeout(timeout); c.setReadTimeout(timeout);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type","text/xml; charset=\"utf-8\"");
            c.setRequestProperty("SOAPAction", "\""+s.type+"#"+action+"\"");
            byte[] bytes=xml.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out=c.getOutputStream()) { out.write(bytes); }
            int status=c.getResponseCode();
            String response=new String(read(status>=400 ? c.getErrorStream() : c.getInputStream()),StandardCharsets.UTF_8);
            if (status>=400) throw new NmpfException("UPnP "+action+" failed (HTTP "+status+"): "+response);
            return response;
        } catch (NmpfException e) { throw e; }
        catch (Exception e) { throw new NmpfException("UPnP SOAP "+action+" failed",e); }
        finally { if (c!=null) c.disconnect(); }
    }

    private static List<InetAddress> localAddresses() throws NmpfException {
        List<InetAddress> result=new ArrayList<InetAddress>();
        try {
            Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();
            while (all!=null && all.hasMoreElements()) {
                NetworkInterface ni=all.nextElement();
                try { if (!ni.isUp() || ni.isLoopback() || ni.isPointToPoint()) continue; }
                catch (SocketException e) { continue; }
                Enumeration<InetAddress> addresses=ni.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress a=addresses.nextElement();
                    if (a instanceof Inet4Address && !a.isLoopbackAddress() && !a.isAnyLocalAddress()
                            && !a.isMulticastAddress() && !result.contains(a)) result.add(a);
                }
            }
        } catch (SocketException e) { throw new NmpfException("Could not enumerate network interfaces",e); }
        return result;
    }

    private static Map<String,String> headers(DatagramPacket packet) {
        String[] lines=new String(packet.getData(),packet.getOffset(),packet.getLength(),
                StandardCharsets.US_ASCII).split("\\r?\\n");
        if (lines.length==0 || !(lines[0].startsWith("HTTP/1.1 200") || lines[0].startsWith("HTTP/1.0 200")))
            return null;
        Map<String,String> result=new HashMap<String,String>();
        for (int i=1;i<lines.length;i++) {
            int colon=lines[i].indexOf(':');
            if (colon>0) result.putIfAbsent(lines[i].substring(0,colon).trim().toLowerCase(Locale.ENGLISH),
                    lines[i].substring(colon+1).trim());
        }
        return result;
    }
    private static String between(String value,String open,String close) {
        int start=value.indexOf(open);
        if (start<0) return null;
        start+=open.length();
        int end=value.indexOf(close,start);
        return end<0 ? null : value.substring(start,end);
    }

    private static String maxAge(String value) {
        if (value==null) return null;
        String lower=value.toLowerCase(Locale.ENGLISH);
        int from=0, i;
        while ((i=lower.indexOf("max-age",from))>=0) {
            int p=i+7;
            while (p<value.length() && Character.isWhitespace(value.charAt(p))) p++;
            if (p<value.length() && value.charAt(p++)=='=') {
                while (p<value.length() && Character.isWhitespace(value.charAt(p))) p++;
                int start=p;
                while (p<value.length() && value.charAt(p)>='0' && value.charAt(p)<='9') p++;
                if (p>start) return value.substring(start,p);
            }
            from=i+7;
        }
        return null;
    }
    private static boolean gatewayTarget(String value) {
        if (value==null) return false;
        String s=value.toLowerCase(Locale.ENGLISH);
        return s.startsWith("urn:schemas-upnp-org:device:internetgatewaydevice:")
                || s.startsWith("urn:schemas-upnp-org:service:wanipconnection:")
                || s.startsWith("urn:schemas-upnp-org:service:wanpppconnection:");
    }
    private static boolean mappingService(String type) {
        return type!=null && (type.startsWith("urn:schemas-upnp-org:service:WANIPConnection:")
                || type.startsWith("urn:schemas-upnp-org:service:WANPPPConnection:"));
    }
    private static int score(String type) {
        int rank=type.startsWith("urn:schemas-upnp-org:service:WANIPConnection:") ? 1000 : 0;
        int colon=type.lastIndexOf(':');
        if (colon>=0) {
            String version=type.substring(colon+1);
            if (!version.isEmpty()) {
                for (int i=0;i<version.length();i++)
                    if (version.charAt(i)<'0' || version.charAt(i)>'9') return rank;
                return rank+Integer.parseInt(version);
            }
        }
        return rank;
    }
    private static String child(Element e,String name) {
        NodeList n=e.getElementsByTagName(name);
        return n.getLength()==0 ? null : n.item(0).getTextContent().trim();
    }
    private static String tag(String name,Object value) { return "<"+name+">"+value+"</"+name+">"; }
    private static String escape(String s) {
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("'","&apos;");
    }
    private static byte[] read(InputStream in) throws IOException {
        if (in==null) return new byte[0];
        try (InputStream input=in; ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] b=new byte[4096]; int n;
            while ((n=input.read(b))!=-1) out.write(b,0,n);
            return out.toByteArray();
        }
    }

    static final class Service {
        final URL control;
        final String type,interfaceName;
        final InetAddress gatewayAddress,localAddress;
        Service(URL control,String type,InetAddress gateway,InetAddress local,String name) {
            this.control=control; this.type=type; gatewayAddress=gateway; localAddress=local; interfaceName=name;
        }
    }
}
