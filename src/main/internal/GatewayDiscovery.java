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
        Map<String,Found> found=new LinkedHashMap<String,Found>();
        Future<List<UpnpIgdClient.Service>> upnp=pool.submit(() -> new UpnpIgdClient(timeout).discoverAll());
        List<Future<GatewayInfo>> probes=new ArrayList<Future<GatewayInfo>>();
        for (DefaultGatewayResolver.GatewayRoute route:routes) {
            probes.add(pool.submit(() -> probe(route,MappingProtocol.PCP,timeout)));
            probes.add(pool.submit(() -> probe(route,MappingProtocol.NAT_PMP,timeout)));
        }

        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(timeout*2L+1000L);
        try {
            for (Future<GatewayInfo> future:probes) {
                GatewayInfo g=get(future,deadline);
                if (g!=null) add(found,g);
            }
            List<UpnpIgdClient.Service> services=get(upnp,deadline);
            if (services!=null) for (UpnpIgdClient.Service s:services)
                add(found,s.gatewayAddress,s.localAddress,s.interfaceName,MappingProtocol.UPNP_IGD,null);
        } finally {
            upnp.cancel(true);
            for (Future<GatewayInfo> f:probes) f.cancel(true);
            pool.shutdownNow();
        }

        List<GatewayInfo> result=new ArrayList<GatewayInfo>();
        for (Found f:found.values())
            result.add(new GatewayInfo(f.gateway,f.local,f.name,f.protocols,f.external));
        return Collections.unmodifiableList(result);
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

    private static void add(Map<String,Found> map,GatewayInfo info) {
        String key=info.getGatewayAddress().getHostAddress()+"|"
                +(info.getLocalAddress()==null ? "" : info.getLocalAddress().getHostAddress());
        Found f=map.get(key);
        if (f==null) {
            f=new Found(info.getGatewayAddress(),info.getLocalAddress(),info.getInterfaceName());
            map.put(key,f);
        }
        f.protocols.addAll(info.getSupportedProtocols());
        if (f.external==null) f.external=info.getExternalAddress();
    }

    private static void add(Map<String,Found> map,InetAddress gateway,InetAddress local,String name,
            MappingProtocol protocol,InetAddress external) {
        String key=gateway.getHostAddress()+"|"+(local==null ? "" : local.getHostAddress());
        Found f=map.get(key);
        if (f==null) { f=new Found(gateway,local,name); map.put(key,f); }
        f.protocols.add(protocol);
        if (f.external==null) f.external=external;
    }

    private static final class Found {
        final InetAddress gateway,local;
        final String name;
        final Set<MappingProtocol> protocols=EnumSet.noneOf(MappingProtocol.class);
        InetAddress external;
        Found(InetAddress gateway,InetAddress local,String name) {
            this.gateway=gateway; this.local=local; this.name=name;
        }
    }
}
