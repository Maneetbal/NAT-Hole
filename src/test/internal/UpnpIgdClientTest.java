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

    @Test public void refusesSavedControlUrlsOutsideOriginalGateway() throws Exception {
        PortMappingRequest request=PortMappingRequest.builder().internalPort(25565)
                .externalPort(25565).protocol(TransportProtocol.TCP).build();
        PortMappingResult mapping=new PortMappingResult(MappingProtocol.UPNP_IGD,25565,25565,3600,
                null,null,InetAddress.getByName("192.168.1.1"),
                "http://example.com/control","urn:schemas-upnp-org:service:WANIPConnection:1");
        try {
            new UpnpIgdClient(100).unmap(request,mapping);
            fail("Expected an untrusted endpoint to be rejected");
        } catch (NmpfException expected) {
            assertTrue(expected.getMessage().contains("original gateway"));
        }
    }

}
