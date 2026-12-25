package io.github.that1tg.nmpflib.internal;

import io.github.that1tg.nmpflib.*;
import java.net.InetAddress;
import java.util.*;

/** Discovers UPnP IGD devices and reports their gateway/interface details. */
public final class GatewayDiscovery {
    private GatewayDiscovery() {}

    public static List<GatewayInfo> discover(int timeout,InetAddress configuredGateway) throws NmpfException {
        List<GatewayInfo> result=new ArrayList<GatewayInfo>();
        for (UpnpIgdClient.Service service:new UpnpIgdClient(timeout).discoverAll()) {
            if (configuredGateway!=null && !configuredGateway.equals(service.gatewayAddress)) continue;
            result.add(new GatewayInfo(service.gatewayAddress,service.localAddress,service.interfaceName,
                    Collections.singleton(MappingProtocol.UPNP_IGD),null));
        }
        return Collections.unmodifiableList(result);
    }
}
