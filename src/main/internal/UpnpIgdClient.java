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
    private static final String TARGET="urn:schemas-upnp-org:device:InternetGatewayDevice:1";
    private static final int MAX_RESPONSE_BYTES=65536;
    private static final int MAX_DESCRIPTIONS=8;
    private final int timeout;
    public UpnpIgdClient(int timeout) { this.timeout=timeout; }

    List<Service> discoverAll() throws NmpfException {
        List<InetAddress> locals=localAddresses();
        if (locals.isEmpty()) throw new NmpfException("No IPv4 interface for UPnP");
        ExecutorService pool=Executors.newFixedThreadPool(Math.min(8,locals.size()));
        List<Future<List<Service>>> futures=new ArrayList<Future<List<Service>>>();
        try {
            for (final InetAddress local:locals) futures.add(pool.submit(() -> discoverOn(local)));
            Map<String,Service> found=new LinkedHashMap<String,Service>();
            long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeout*2L+750L);
            for (Future<List<Service>> f:futures) try {
                long remaining=deadline-System.nanoTime();
                if (remaining<=0) { f.cancel(true); continue; }
                for (Service s:f.get(remaining,TimeUnit.NANOSECONDS))
                    found.put(s.gatewayAddress.getHostAddress()+"|"+s.localAddress+"|"+s.control,s);
            } catch (InterruptedException e) {
                for (Future<?> pending:futures) pending.cancel(true);
                Thread.currentThread().interrupt();
                throw new NmpfException("UPnP discovery interrupted",e);
            } catch (Exception e) { f.cancel(true); }
            if (found.isEmpty()) throw new NmpfException("No UPnP IGD response");
            return Collections.unmodifiableList(new ArrayList<Service>(found.values()));
        } finally {
            pool.shutdownNow();
            if (!Thread.currentThread().isInterrupted()) try {
                pool.awaitTermination(timeout,TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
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
        throw new NmpfException("No UPnP gateway accepted mapping",failure);
    }

    /** Renews through the saved control endpoint before falling back to SSDP discovery. */
    public PortMappingResult renew(PortMappingRequest request,PortMappingResult mapping) throws NmpfException {
        if (request==null) throw new IllegalArgumentException("request is required");
        if (mapping==null) throw new IllegalArgumentException("mapping is required");
        Service saved;
        try { saved=storedService(mapping); }
        catch (NmpfException e) { return fallback(request,mapping.getGatewayAddress(),e); }
        if (saved==null) return map(request,mapping.getGatewayAddress());
        try {
            InetAddress local=DatagramSupport.localAddress(saved.gatewayAddress);
            NetworkInterface network=NetworkInterface.getByInetAddress(local);
            Service target=new Service(saved.control,saved.type,saved.gatewayAddress,local,
                    network==null ? null : network.getName());
            return map(request,target);
        } catch (NmpfException | SocketException e) {
            return fallback(request,mapping.getGatewayAddress(),e);
        }
    }

    private PortMappingResult fallback(PortMappingRequest request,InetAddress gateway,Exception failure)
            throws NmpfException {
        try { return map(request,gateway); }
        catch (NmpfException e) { e.addSuppressed(failure); throw e; }
    }

    public void unmap(PortMappingRequest r,PortMappingResult m) throws NmpfException {
        NmpfException failure=null;
        Service saved=null;
        try { saved=storedService(m); }
        catch (NmpfException e) { failure=e; }
        if (saved!=null) {
            try {
                soap(saved,"DeletePortMapping",mappingBody(r,m.getExternalPort(),false,saved));
                return;
            } catch (NmpfException e) { failure=e; }
        }
        List<Service> discovered;
        try { discovered=discoverAll(); }
        catch (NmpfException e) {
            if (failure!=null) e.addSuppressed(failure);
            throw e;
        }
        for (Service s:discovered) {
            if (m.getGatewayAddress()!=null && !m.getGatewayAddress().equals(s.gatewayAddress)) continue;
            try { soap(s,"DeletePortMapping",mappingBody(r,m.getExternalPort(),false,s)); return; }
            catch (NmpfException e) {
                if (failure==null) failure=e;
                else failure.addSuppressed(e);
            }
        }
        throw new NmpfException("UPnP mapping removal failed",failure);
    }

    private static Service storedService(PortMappingResult mapping) throws NmpfException {
        String control=mapping.getUpnpControlUrl(), type=mapping.getUpnpServiceType();
        if (control==null || type==null) return null;
        try {
            URL url=new URL(control);
            if (!trustedEndpoint(url,mapping.getGatewayAddress()))
                throw new MalformedURLException("UPnP control URL is not on the original gateway");
            return new Service(url,type,mapping.getGatewayAddress(),null,null);
        } catch (MalformedURLException e) {
            throw new NmpfException("Stored UPnP control URL is invalid or not on the original gateway",e);
        }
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
                r.getLifetimeSeconds(),external,null,s.gatewayAddress,s.control.toExternalForm(),s.type);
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
        Set<String> locations=new HashSet<String>();
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeout);
        try (DatagramSocket socket=new DatagramSocket(new InetSocketAddress(local,0))) {
            InetAddress multicast=InetAddress.getByName(GROUP);
            int mx=Math.max(1,Math.min(2,timeout/1000));
            byte[] requestData=("M-SEARCH * HTTP/1.1\r\nHOST: "+GROUP+":"+PORT
                    +"\r\nMAN: \"ssdp:discover\"\r\nMX: "+mx+"\r\nST: "+TARGET+"\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII);
            socket.send(new DatagramPacket(requestData,requestData.length,multicast,PORT));
            while (locations.size()<MAX_DESCRIPTIONS) {
                long remaining=deadline-System.nanoTime();
                if (remaining<=0) break;
                socket.setSoTimeout((int)Math.max(1,Math.min(Integer.MAX_VALUE,
                        TimeUnit.NANOSECONDS.toMillis(remaining))));
                byte[] data=new byte[4096];
                DatagramPacket packet=new DatagramPacket(data,data.length);
                try { socket.receive(packet); } catch (SocketTimeoutException e) { break; }
                String[] h=headers(packet);
                if (h==null || !gatewayTarget(h[0])) continue;
                try {
                    URL location=new URL(h[1]);
                    if (!trustedEndpoint(location,packet.getAddress()) || !acceptLocation(locations,h[1])) continue;
                    Service s=description(location,packet.getAddress(),local,deadline);
                    if (s!=null) found.put(s.gatewayAddress+"|"+s.control,s);
                } catch (Exception ignored) {}
            }
        } catch (Exception ignored) {}
        return new ArrayList<Service>(found.values());
    }

    private Service description(URL location,InetAddress gateway,InetAddress local,long deadline) throws Exception {
        HttpURLConnection c=(HttpURLConnection)location.openConnection();
        int remaining=remainingTimeout(deadline);
        c.setConnectTimeout(remaining); c.setReadTimeout(remaining);
        c.setInstanceFollowRedirects(false);
        try {
            int status=c.getResponseCode();
            if (status<200 || status>=300) throw new IOException("UPnP description HTTP "+status);
            c.setReadTimeout(remainingTimeout(deadline));
            byte[] document=read(c.getInputStream());
            XMLInputFactory f=XMLInputFactory.newFactory();
            f.setProperty(XMLInputFactory.SUPPORT_DTD,false);
            f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES,false);
            f.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD,"");
            XMLStreamReader x=f.createXMLStreamReader(new ByteArrayInputStream(document));
            String base=null,type=null,control=null,bestType=null,bestControl=null;
            while (x.hasNext()) {
                int event=x.next();
                if (event==XMLStreamConstants.START_ELEMENT) {
                    String name=x.getLocalName();
                    if ("URLBase".equals(name)) base=x.getElementText();
                    else if ("service".equals(name)) type=control=null;
                    else if ("serviceType".equals(name)) type=x.getElementText();
                    else if ("controlURL".equals(name)) control=x.getElementText();
                } else if (event==XMLStreamConstants.END_ELEMENT && "service".equals(x.getLocalName())) {
                    if (mappingService(type) && control!=null && !control.isEmpty()
                            && (bestControl==null || type.startsWith("urn:schemas-upnp-org:service:WANIPConnection:")
                            && !bestType.startsWith("urn:schemas-upnp-org:service:WANIPConnection:"))) {
                        bestType=type;
                        bestControl=control;
                    }
                }
            }
            x.close();
            if (bestControl==null) return null;
            URL root=base==null || base.trim().isEmpty() ? location : new URL(base.trim());
            URL controlUrl=new URL(root,bestControl);
            if (!trustedEndpoint(root,gateway) || !trustedEndpoint(controlUrl,gateway)) return null;
            NetworkInterface ni=NetworkInterface.getByInetAddress(local);
            return new Service(controlUrl,bestType,gateway,local,ni==null ? null : ni.getName());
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
            c.setInstanceFollowRedirects(false);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type","text/xml; charset=\"utf-8\"");
            c.setRequestProperty("SOAPAction", "\""+s.type+"#"+action+"\"");
            byte[] bytes=xml.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out=c.getOutputStream()) { out.write(bytes); }
            int status=c.getResponseCode();
            String response=new String(read(status>=400 ? c.getErrorStream() : c.getInputStream()),StandardCharsets.UTF_8);
            if (status<200 || status>=300) throw new NmpfException("UPnP "+action+" failed (HTTP "+status+"): "+response);
            return response;
        } catch (NmpfException e) { throw e; }
        catch (Exception e) { throw new NmpfException("UPnP "+action+" failed",e); }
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
        } catch (SocketException e) { throw new NmpfException("Network interface enumeration failed",e); }
        return result;
    }

    static boolean acceptLocation(Set<String> locations,String location) {
        return location!=null && locations.size()<MAX_DESCRIPTIONS && locations.add(location);
    }

    private static int remainingTimeout(long deadline) throws SocketTimeoutException {
        long remaining=deadline-System.nanoTime();
        if (remaining<=0) throw new SocketTimeoutException("UPnP discovery deadline elapsed");
        return (int)Math.max(1,Math.min(Integer.MAX_VALUE,TimeUnit.NANOSECONDS.toMillis(remaining)));
    }

    static boolean trustedEndpoint(URL url,InetAddress gateway) {
        if (url==null || gateway==null || !(gateway instanceof Inet4Address)
                || url.getUserInfo()!=null || url.getRef()!=null
                || !("http".equalsIgnoreCase(url.getProtocol())
                || "https".equalsIgnoreCase(url.getProtocol()))) return false;
        String host=url.getHost();
        if (!host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}")) return false;
        try { return gateway.equals(InetAddress.getByName(host)); }
        catch (UnknownHostException e) { return false; }
    }

    private static String[] headers(DatagramPacket packet) {
        String raw=new String(packet.getData(),packet.getOffset(),packet.getLength(),StandardCharsets.US_ASCII);
        String[] lines=raw.split("\\r?\\n");
        if (!(lines[0].startsWith("HTTP/1.1 200") || lines[0].startsWith("HTTP/1.0 200"))) return null;
        String st=null,location=null;
        for (int i=1;i<lines.length;i++) {
            String line=lines[i];
            int colon=line.indexOf(':');
            if (colon<=0) continue;
            String key=line.substring(0,colon).trim();
            if (st==null && "st".equalsIgnoreCase(key)) st=line.substring(colon+1).trim();
            else if (location==null && "location".equalsIgnoreCase(key)) location=line.substring(colon+1).trim();
        }
        return new String[] {st,location};
    }
    private static String between(String value,String open,String close) {
        int start=value.indexOf(open);
        if (start<0) return null;
        start+=open.length();
        int end=value.indexOf(close,start);
        return end<0 ? null : value.substring(start,end);
    }

    private static boolean gatewayTarget(String value) {
        return value!=null && value.regionMatches(true,0,"urn:schemas-upnp-org:device:internetgatewaydevice:",0,50);
    }
    private static boolean mappingService(String type) {
        return type!=null && (type.regionMatches(true,0,"urn:schemas-upnp-org:service:wanipconnection:",0,45)
                || type.regionMatches(true,0,"urn:schemas-upnp-org:service:wanpppconnection:",0,46));
    }
    private static String tag(String name,Object value) { return "<"+name+">"+value+"</"+name+">"; }
    private static String tag(String name,int value) { return "<"+name+">"+value+"</"+name+">"; }
    private static String escape(String s) {
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("'","&apos;");
    }
    static byte[] read(InputStream in) throws IOException {
        if (in==null) return new byte[0];
        try (InputStream input=in) {
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] b=new byte[4096]; int n;
            while ((n=input.read(b))!=-1) {
                if (out.size()+n>MAX_RESPONSE_BYTES) throw new IOException("UPnP response too large");
                out.write(b,0,n);
            }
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
