package io.github.that1tg.nmpflib.internal;

import io.github.that1tg.nmpflib.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import javax.xml.XMLConstants;
import javax.xml.stream.*;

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
                String[] h=headers(packet);
                if (h==null || h[0]==null || !gatewayTarget(h[1])
                        || "0".equals(maxAge(h[2]))) continue;
                try {
                    URL location=new URL(h[3]);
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
            XMLInputFactory f=XMLInputFactory.newFactory();
            f.setProperty(XMLInputFactory.SUPPORT_DTD,false);
            f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
            f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD,"");
            XMLStreamReader x=f.createXMLStreamReader(c.getInputStream());
            String base=null,type=null,control=null,bestType=null,bestControl=null;
            int best=-1; boolean service=false;
            while (x.hasNext()) {
                int event=x.next();
                if (event==XMLStreamConstants.START_ELEMENT) {
                    String name=x.getLocalName();
                    if ("URLBase".equals(name)) base=x.getElementText();
                    else if ("service".equals(name)) { service=true; type=control=null; }
                    else if (service && "serviceType".equals(name)) type=x.getElementText();
                    else if (service && "controlURL".equals(name)) control=x.getElementText();
                } else if (event==XMLStreamConstants.END_ELEMENT && "service".equals(x.getLocalName())) {
                    if (mappingService(type) && control!=null && !control.isEmpty()) {
                        int rank=score(type);
                        if (rank>best) { best=rank; bestType=type; bestControl=control; }
                    }
                    service=false;
                }
            }
            x.close();
            if (bestControl==null) return null;
            URL root=base==null || base.trim().isEmpty() ? location : new URL(base.trim());
            NetworkInterface ni=NetworkInterface.getByInetAddress(local);
            return new Service(new URL(root,bestControl),bestType,gateway,local,ni==null ? null : ni.getName());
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

    private static String[] headers(DatagramPacket packet) {
        String raw=new String(packet.getData(),packet.getOffset(),packet.getLength(),StandardCharsets.US_ASCII);
        int line=raw.indexOf('\n');
        if (line<0 || !(raw.startsWith("HTTP/1.1 200") || raw.startsWith("HTTP/1.0 200"))) return null;
        String[] h=new String[4];
        for (int p=line+1;p<raw.length();) {
            int end=raw.indexOf('\n',p);
            if (end<0) end=raw.length();
            int colon=raw.indexOf(':',p);
            if (colon>p && colon<end) {
                int n=colon-p, index=-1;
                if (n==3 && raw.regionMatches(true,p,"usn",0,3)) index=0;
                else if (n==2 && raw.regionMatches(true,p,"st",0,2)) index=1;
                else if (n==13 && raw.regionMatches(true,p,"cache-control",0,13)) index=2;
                else if (n==8 && raw.regionMatches(true,p,"location",0,8)) index=3;
                if (index>=0 && h[index]==null) h[index]=raw.substring(colon+1,end).trim();
            }
            p=end+1;
        }
        return h;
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
        int i;
        for (i=0;i<=value.length()-7;i++) if (value.regionMatches(true,i,"max-age",0,7)) {
            int p=i+7;
            while (p<value.length() && Character.isWhitespace(value.charAt(p))) p++;
            if (p<value.length() && value.charAt(p++)=='=') {
                while (p<value.length() && Character.isWhitespace(value.charAt(p))) p++;
                int start=p;
                while (p<value.length() && value.charAt(p)>='0' && value.charAt(p)<='9') p++;
                if (p>start) return value.substring(start,p);
            }
        }
        return null;
    }
    private static boolean gatewayTarget(String value) {
        if (value==null) return false;
        return value.regionMatches(true,0,"urn:schemas-upnp-org:device:internetgatewaydevice:",0,50)
                || value.regionMatches(true,0,"urn:schemas-upnp-org:service:wanipconnection:",0,45)
                || value.regionMatches(true,0,"urn:schemas-upnp-org:service:wanpppconnection:",0,46);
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
