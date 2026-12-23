package io.github.that1tg.nmpflib.internal;

import io.github.that1tg.nmpflib.*;
import java.net.InetAddress;
import java.util.*;
import java.util.concurrent.*;

/** Runs independent discovery providers concurrently and merges by gateway/interface. */
public final class GatewayDiscovery {
    private GatewayDiscovery() {}

    public static List<GatewayInfo> discover(int timeout,InetAddress configuredGateway) throws NmpfException {
        List<DefaultGatewayResolver.GatewayRoute> routes=new ArrayList<DefaultGatewayResolver.GatewayRoute>(
                DefaultGatewayResolver.discover(timeout));
        if (configuredGateway!=null) routes.add(DefaultGatewayResolver.forGateway(configuredGateway));

        ExecutorService pool=Executors.newFixedThreadPool(Math.min(8,Math.max(1,1+routes.size()*2)));
        Map<String,GatewayInfo> found=new LinkedHashMap<String,GatewayInfo>();
        Future<List<UpnpIgdClient.Service>> upnp=pool.submit(() -> new UpnpIgdClient(timeout).discoverAll());
        List<Future<GatewayInfo>> probes=new ArrayList<Future<GatewayInfo>>();
        for (DefaultGatewayResolver.GatewayRoute route:routes) {
            probes.add(pool.submit(() -> probe(route,MappingProtocol.PCP,timeout)));
            probes.add(pool.submit(() -> probe(route,MappingProtocol.NAT_PMP,timeout)));
        }

        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeout*2L+1000L);
        try {
            for (Future<GatewayInfo> future:probes) {
                GatewayInfo info=get(future,deadline);
                if (info!=null) add(found,info);
            }
            List<UpnpIgdClient.Service> services=get(upnp,deadline);
            if (services!=null) for (UpnpIgdClient.Service s:services)
                add(found,new GatewayInfo(s.gatewayAddress,s.localAddress,s.interfaceName,
                        Collections.singleton(MappingProtocol.UPNP_IGD),null));
        } finally {
            upnp.cancel(true);
            for (Future<GatewayInfo> f:probes) f.cancel(true);
            pool.shutdownNow();
        }
        return Collections.unmodifiableList(new ArrayList<GatewayInfo>(found.values()));
    }

    private static <T> T get(Future<T> future,long deadline) {
        try {
            long left=deadline-System.nanoTime();
            return left>0 ? future.get(left,TimeUnit.NANOSECONDS) : null;
        } catch (Exception e) { future.cancel(true); return null; }
    }

    private static GatewayInfo probe(DefaultGatewayResolver.GatewayRoute route,MappingProtocol protocol,int timeout) {
        try {
            InetAddress external=null;
            if (protocol==MappingProtocol.PCP) {
                if (!PcpClient.probe(route.gateway,timeout)) return null;
            } else external=NatPmpClient.discoverExternalAddress(route.gateway,timeout);
            return new GatewayInfo(route.gateway,route.local,route.interfaceName,
                    Collections.singleton(protocol),external);
        } catch (Exception e) { return null; }
    }

    private static void add(Map<String,GatewayInfo> map,GatewayInfo info) {
        InetAddress gateway=info.getGatewayAddress(), local=info.getLocalAddress();
        String key=gateway.getHostAddress()+"|"+(local==null ? "" : local.getHostAddress());
        GatewayInfo old=map.get(key);
        if (old==null) { map.put(key,info); return; }
        Set<MappingProtocol> protocols=EnumSet.copyOf(old.getSupportedProtocols());
        protocols.addAll(info.getSupportedProtocols());
        map.put(key,new GatewayInfo(gateway,local,
                old.getInterfaceName()==null ? info.getInterfaceName() : old.getInterfaceName(),
                protocols,old.getExternalAddress()==null ? info.getExternalAddress() : old.getExternalAddress()));
    }
}
