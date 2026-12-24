package io.github.that1tg.nmpflib.internal;

import com.sun.net.httpserver.HttpServer;
import io.github.that1tg.nmpflib.*;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

public class UpnpIgdClientTest {
    @Test public void unmapUsesSavedControlEndpointWithoutRediscovery() throws Exception {
        final AtomicReference<String> body=new AtomicReference<String>();
        final AtomicReference<String> action=new AtomicReference<String>();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/control",exchange -> {
            body.set(read(exchange.getRequestBody()));
            action.set(exchange.getRequestHeaders().getFirst("SOAPAction"));
            exchange.sendResponseHeaders(200,-1);
            exchange.close();
        });
        server.start();
        try {
            int port=server.getAddress().getPort();
            String type="urn:schemas-upnp-org:service:WANIPConnection:1";
            PortMappingRequest request=PortMappingRequest.builder().internalPort(25565)
                    .externalPort(25565).protocol(TransportProtocol.UDP).build();
            PortMappingResult mapping=new PortMappingResult(MappingProtocol.UPNP_IGD,25565,32000,3600,
                    null,null,InetAddress.getByName("127.0.0.1"),
                    "http://127.0.0.1:"+port+"/control",type);

            new UpnpIgdClient(1000).unmap(request,mapping);

            assertEquals("\""+type+"#DeletePortMapping\"",action.get());
            assertTrue(body.get().contains("<NewExternalPort>32000</NewExternalPort>"));
            assertTrue(body.get().contains("<NewProtocol>UDP</NewProtocol>"));
        } finally {
            server.stop(0);
        }
    }

    private static String read(InputStream input) throws IOException {
        try (InputStream in=input; ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[1024];
            int count;
            while ((count=in.read(buffer))!=-1) out.write(buffer,0,count);
            return new String(out.toByteArray(),StandardCharsets.UTF_8);
        }
    }
    @Test public void rejectsOversizedSoapResponses() throws Exception {
        byte[] body=new byte[65537];
        try {
            UpnpIgdClient.read(new ByteArrayInputStream(body));
            fail("Expected response size limit");
        } catch (IOException expected) {
            assertTrue(expected.getMessage().contains("too large"));
        }
    }

    @Test public void acceptsSoapResponsesAtSizeLimit() throws Exception {
        byte[] body=new byte[65536];
        assertEquals(body.length,UpnpIgdClient.read(new ByteArrayInputStream(body)).length);
    }

    @Test public void rejectsUntrustedUpnpEndpoints() throws Exception {
        InetAddress gateway=InetAddress.getByName("192.168.1.1");
        assertTrue(UpnpIgdClient.trustedEndpoint(new java.net.URL("http://192.168.1.1:1900/device.xml"),gateway));
        assertFalse(UpnpIgdClient.trustedEndpoint(new java.net.URL("http://192.168.1.2/device.xml"),gateway));
        assertFalse(UpnpIgdClient.trustedEndpoint(new java.net.URL("http://example.com/device.xml"),gateway));
        assertFalse(UpnpIgdClient.trustedEndpoint(new java.net.URL("http://192.168.1.1@evil.example/device.xml"),gateway));
        assertFalse(UpnpIgdClient.trustedEndpoint(new java.net.URL("file:/etc/passwd"),gateway));
    }

    @Test public void unmapFallsBackToDiscoveryWhenSavedControlUrlIsUntrusted() throws Exception {
        PortMappingRequest request=PortMappingRequest.builder().internalPort(25565)
                .externalPort(25565).protocol(TransportProtocol.TCP).build();
        PortMappingResult mapping=new PortMappingResult(MappingProtocol.UPNP_IGD,25565,25565,3600,
                null,null,InetAddress.getByName("192.0.2.1"),
                "http://example.com/control","urn:schemas-upnp-org:service:WANIPConnection:1");
        try {
            new UpnpIgdClient(100).unmap(request,mapping);
            fail("Expected discovery to fail without the original gateway");
        } catch (NmpfException expected) {
            assertTrue(expected.getSuppressed().length>0);
            assertTrue(expected.getSuppressed()[0].getMessage().contains("original gateway"));
        }
    }

    @Test public void renewFallsBackToDiscoveryWhenSavedControlUrlIsUntrusted() throws Exception {
        PortMappingRequest request=PortMappingRequest.builder().internalPort(25565)
                .externalPort(25565).protocol(TransportProtocol.TCP).build();
        PortMappingResult mapping=new PortMappingResult(MappingProtocol.UPNP_IGD,25565,25565,3600,
                null,null,InetAddress.getByName("192.0.2.1"),
                "http://example.com/control","urn:schemas-upnp-org:service:WANIPConnection:1");
        try {
            new UpnpIgdClient(100).renew(request,mapping);
            fail("Expected discovery to fail without the original gateway");
        } catch (NmpfException expected) {
            assertTrue(expected.getSuppressed().length>0);
            assertTrue(expected.getSuppressed()[0].getMessage().contains("original gateway"));
        }
    }

    @Test public void renewUsesSavedControlEndpointWithoutSsdPDiscovery() throws Exception {
        final AtomicReference<String> actions=new AtomicReference<String>("");
        final AtomicReference<String> mappingBody=new AtomicReference<String>();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/control",exchange -> {
            String action=exchange.getRequestHeaders().getFirst("SOAPAction");
            String body=read(exchange.getRequestBody());
            actions.set(actions.get()+"\n"+action);
            if (action!=null && action.contains("#AddPortMapping")) mappingBody.set(body);
            byte[] response=action!=null && action.contains("#GetExternalIPAddress")
                    ? "<NewExternalIPAddress>198.51.100.9</NewExternalIPAddress>".getBytes(StandardCharsets.UTF_8)
                    : new byte[0];
            exchange.sendResponseHeaders(200,response.length==0 ? -1 : response.length);
            if (response.length>0) exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            int port=server.getAddress().getPort();
            String type="urn:schemas-upnp-org:service:WANIPConnection:1";
            PortMappingRequest request=PortMappingRequest.builder().internalPort(25565)
                    .externalPort(25565).protocol(TransportProtocol.TCP).build();
            PortMappingResult mapping=new PortMappingResult(MappingProtocol.UPNP_IGD,25565,32000,3600,
                    null,null,InetAddress.getByName("127.0.0.1"),
                    "http://127.0.0.1:"+port+"/control",type);

            PortMappingResult renewed=NmpfClient.builder().gatewayAddress("127.0.0.1")
                    .timeoutMillis(1000).build().renew(request,mapping);

            assertTrue(actions.get(),actions.get().contains("#AddPortMapping"));
            assertTrue(actions.get(),actions.get().contains("#GetExternalIPAddress"));
            assertTrue(mappingBody.get(),mappingBody.get().contains("<NewInternalClient>127.0.0.1</NewInternalClient>"));
            assertTrue(mappingBody.get(),mappingBody.get().contains("<NewExternalPort>32000</NewExternalPort>"));
            assertFalse(mappingBody.get(),mappingBody.get().contains("<NewExternalPort>25565</NewExternalPort>"));
            assertEquals("198.51.100.9",renewed.getExternalAddress().getHostAddress());
            assertEquals("http://127.0.0.1:"+port+"/control",renewed.getUpnpControlUrl());
        } finally {
            server.stop(0);
        }
    }

    @Test public void deduplicatesAndCapsSsdpLocations() {
        java.util.Set<String> seen=new java.util.HashSet<String>();
        assertTrue(UpnpIgdClient.acceptLocation(seen,"http://192.168.1.1/device.xml"));
        assertFalse(UpnpIgdClient.acceptLocation(seen,"http://192.168.1.1/device.xml"));
        for (int i=2;i<=8;i++)
            assertTrue(UpnpIgdClient.acceptLocation(seen,"http://192.168.1.1/device"+i+".xml"));
        assertEquals(8,seen.size());
        assertFalse(UpnpIgdClient.acceptLocation(seen,"http://192.168.1.1/device9.xml"));
        assertFalse(UpnpIgdClient.acceptLocation(seen,null));
    }

}
