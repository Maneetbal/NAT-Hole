package io.github.that1tg.nmpflib;

import java.lang.reflect.Method;
import org.junit.Test;
import static org.junit.Assert.*;

public class PublicApiTest {
    @Test public void clientApiRemainsPublic() throws Exception {
        publicMethod(NmpfClient.class, "builder");
        publicMethod(NmpfClient.class, "create");
        publicMethod(NmpfClient.class, "forGateway", String.class);
        publicMethod(NmpfClient.class, "discoverGateways");
        publicMethod(NmpfClient.class, "map", PortMappingRequest.class);
        publicMethod(NmpfClient.class, "mapWithProtocol", PortMappingRequest.class, MappingProtocol.class);
        publicMethod(NmpfClient.class, "renew", PortMappingRequest.class, PortMappingResult.class);
        publicMethod(NmpfClient.class, "unmap", PortMappingRequest.class, PortMappingResult.class);

        Class<?> builder=NmpfClient.Builder.class;
        publicMethod(builder, "gatewayAddress", String.class);
        publicMethod(builder, "gatewayAddress", java.net.InetAddress.class);
        publicMethod(builder, "timeoutMillis", int.class);
        publicMethod(builder, "build");
    }

    @Test public void valueTypeApiRemainsPublic() throws Exception {
        publicMethod(GatewayInfo.class, "getGatewayAddress");
        publicMethod(GatewayInfo.class, "getLocalAddress");
        publicMethod(GatewayInfo.class, "getInterfaceName");
        publicMethod(GatewayInfo.class, "getSupportedProtocols");
        publicMethod(GatewayInfo.class, "supports", MappingProtocol.class);
        publicMethod(GatewayInfo.class, "getExternalAddress");

        publicMethod(PortMappingRequest.class, "builder");
        publicMethod(PortMappingRequest.class, "of", int.class, int.class,
                TransportProtocol.class, String.class);
        publicMethod(PortMappingRequest.class, "getInternalPort");
        publicMethod(PortMappingRequest.class, "getExternalPort");
        publicMethod(PortMappingRequest.class, "getLifetimeSeconds");
        publicMethod(PortMappingRequest.class, "getProtocol");
        publicMethod(PortMappingRequest.class, "getDescription");

        publicMethod(PortMappingResult.class, "getProtocol");
        publicMethod(PortMappingResult.class, "getInternalPort");
        publicMethod(PortMappingResult.class, "getExternalPort");
        publicMethod(PortMappingResult.class, "getLifetimeSeconds");
        publicMethod(PortMappingResult.class, "getExternalAddress");
        publicMethod(PortMappingResult.class, "getNonce");
        publicMethod(PortMappingResult.class, "getGatewayAddress");
    }

    private static void publicMethod(Class<?> type, String name, Class<?>... parameters) throws Exception {
        Method method=type.getMethod(name,parameters);
        assertTrue(type.getName()+"."+name+" must remain public",
                java.lang.reflect.Modifier.isPublic(method.getModifiers()));
    }
}
