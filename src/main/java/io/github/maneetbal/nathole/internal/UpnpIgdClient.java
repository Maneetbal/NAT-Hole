package io.github.maneetbal.nathole.internal;

import io.github.maneetbal.nathole.*;
import org.w3c.dom.*;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

public final class UpnpIgdClient {
    private static final String GROUP="239.255.255.250";
    private final int timeout;
    public UpnpIgdClient(int timeout) { this.timeout=timeout; }

    public PortMappingResult map(PortMappingRequest r) throws NatHoleException {
        Service s=discover();
        String xml="<u:AddPortMapping xmlns:u=\""+s.type+"\">"+tag("NewRemoteHost","")
            +tag("NewExternalPort",r.getExternalPort())+tag("NewProtocol",r.getProtocol().name())
            +tag("NewInternalPort",r.getInternalPort())+tag("NewInternalClient",localAddress(s.location))
            +tag("NewEnabled",1)+tag("NewPortMappingDescription",escape(r.getDescription()))
            +tag("NewLeaseDuration",r.getLifetimeSeconds())+"</u:AddPortMapping>";
        soap(s,"AddPortMapping",xml);
        InetAddress wan=null;
        try {
            String response=soap(s,"GetExternalIPAddress","<u:GetExternalIPAddress xmlns:u=\""+s.type+"\"></u:GetExternalIPAddress>");
            Matcher m=Pattern.compile("<NewExternalIPAddress>(.*?)</NewExternalIPAddress>",Pattern.DOTALL).matcher(response);
            if(m.find()&&!m.group(1).trim().isEmpty()) wan=InetAddress.getByName(m.group(1).trim());
        } catch(Exception ignored) { }
        return new PortMappingResult(MappingProtocol.UPNP_IGD,r.getInternalPort(),r.getExternalPort(),r.getLifetimeSeconds(),wan,null);
    }
    public void unmap(PortMappingRequest r,PortMappingResult m) throws NatHoleException {
        Service s=discover();
        soap(s,"DeletePortMapping","<u:DeletePortMapping xmlns:u=\""+s.type+"\">"
            +tag("NewRemoteHost","")+tag("NewExternalPort",m.getExternalPort())
            +tag("NewProtocol",r.getProtocol().name())+"</u:DeletePortMapping>");
    }
    private Service discover() throws NatHoleException {
        String q="M-SEARCH * HTTP/1.1\r\nHOST: "+GROUP+":1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n";
        try(DatagramSocket socket=new DatagramSocket()) {
            socket.setSoTimeout(timeout); byte[] data=q.getBytes(StandardCharsets.US_ASCII);
            socket.send(new DatagramPacket(data,data.length,InetAddress.getByName(GROUP),1900));
            long end=System.currentTimeMillis()+timeout;
            while(System.currentTimeMillis()<end) {
                byte[] buf=new byte[4096]; DatagramPacket p=new DatagramPacket(buf,buf.length); socket.receive(p);
                String text=new String(p.getData(),p.getOffset(),p.getLength(),StandardCharsets.US_ASCII);
                Matcher m=Pattern.compile("(?im)^LOCATION:\\s*(https?://[^\\r\\n]+)").matcher(text);
                if(m.find()) return description(m.group(1).trim());
            }
        } catch(SocketTimeoutException ex) { throw new NatHoleException("No UPnP IGD responded to SSDP discovery",ex); }
        catch(Exception ex) { throw new NatHoleException("UPnP discovery failed",ex); }
        throw new NatHoleException("No compatible UPnP service found");
    }
    private Service description(String location) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(location).openConnection();
        c.setConnectTimeout(timeout); c.setReadTimeout(timeout);
        try {
            DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);
            f.setFeature("http://xml.org/sax/features/external-general-entities",false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);
            f.setXIncludeAware(false); f.setExpandEntityReferences(false);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD,""); f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA,"");
            Document d=f.newDocumentBuilder().parse(c.getInputStream());
            NodeList list=d.getElementsByTagName("service"); URL base=new URL(location);
            for(int i=0;i<list.getLength();i++) {
                Element e=(Element)list.item(i); String type=child(e,"serviceType");
                if(type.contains(":WANIPConnection:")||type.contains(":WANPPPConnection:"))
                    return new Service(location,new URL(base,child(e,"controlURL")).toString(),type);
            }
            throw new NatHoleException("UPnP device has no WANIPConnection/WANPPPConnection service");
        } finally { c.disconnect(); }
    }
    private String soap(Service s,String action,String body) throws NatHoleException {
        String envelope="<?xml version=\"1.0\" encoding=\"utf-8\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"+body+"</s:Body></s:Envelope>";
        HttpURLConnection c=null;
        try {
            c=(HttpURLConnection)new URL(s.control).openConnection(); c.setConnectTimeout(timeout); c.setReadTimeout(timeout);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type","text/xml; charset=\"utf-8\"");
            c.setRequestProperty("SOAPAction","\""+s.type+"#"+action+"\"");
            byte[] bytes=envelope.getBytes(StandardCharsets.UTF_8); c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=c.getOutputStream()) { out.write(bytes); }
            int status=c.getResponseCode(); InputStream in=status>=400?c.getErrorStream():c.getInputStream();
            String response=new String(read(in),StandardCharsets.UTF_8);
            if(status>=400) throw new NatHoleException("UPnP "+action+" failed (HTTP "+status+"): "+response);
            return response;
        } catch(NatHoleException ex) { throw ex; }
        catch(Exception ex) { throw new NatHoleException("UPnP SOAP "+action+" failed",ex); }
        finally { if(c!=null)c.disconnect(); }
    }
    private static String localAddress(String location) throws NatHoleException {
        try {
            URL u=new URL(location);
            try(DatagramSocket s=new DatagramSocket()) {
                s.connect(InetAddress.getByName(u.getHost()),u.getPort()>0?u.getPort():80);
                return s.getLocalAddress().getHostAddress();
            }
        } catch(Exception ex) {
            throw new NatHoleException("Could not determine the local address for the UPnP gateway",ex);
        }
    }
    private static String child(Element e,String name) {
        NodeList n=e.getElementsByTagName(name); return n.getLength()==0?"":n.item(0).getTextContent().trim();
    }
    private static String tag(String n,Object v) { return "<"+n+">"+v+"</"+n+">"; }
    private static String escape(String s) { return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;"); }
    private static byte[] read(InputStream in) throws IOException {
        if(in==null)return new byte[0]; try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] b=new byte[4096]; int n; while((n=input.read(b))!=-1)out.write(b,0,n); return out.toByteArray();
        }
    }
    private static final class Service {
        final String location,control,type;
        Service(String l,String c,String t){location=l;control=c;type=t;}
    }
}
