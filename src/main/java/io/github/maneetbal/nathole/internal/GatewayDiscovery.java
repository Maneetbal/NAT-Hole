package io.github.maneetbal.nathole.internal;

import io.github.maneetbal.nathole.GatewayInfo;
import io.github.maneetbal.nathole.MappingProtocol;
import io.github.maneetbal.nathole.NatHoleException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Coordinates independent protocol discovery providers and merges their results per gateway/interface.
 * Discovery only probes for support; it never creates a port mapping.
 */
public final class GatewayDiscovery {
    private GatewayDiscovery() { }

    public static List<GatewayInfo> discover(int timeoutMillis, InetAddress configuredGateway)
            throws NatHoleException {
        Map<String, MutableGateway> found = new LinkedHashMap<String, MutableGateway>();
        List<DefaultGatewayResolver.GatewayRoute> routes =
                new ArrayList<DefaultGatewayResolver.GatewayRoute>(DefaultGatewayResolver.discover(timeoutMillis));
        if (configuredGateway != null) {
            DefaultGatewayResolver.GatewayRoute explicit =
                    DefaultGatewayResolver.forGateway(configuredGateway, timeoutMillis);
            if (explicit != null) {
                routes.add(explicit);
            }
        }

        int taskCount = 1 + routes.size() * 2;
        ExecutorService executor = Executors.newFixedThreadPool(Math.min(8, Math.max(1, taskCount)));
        Future<List<UpnpIgdClient.Service>> upnpFuture = executor.submit(
                new Callable<List<UpnpIgdClient.Service>>() {
                    public List<UpnpIgdClient.Service> call() throws NatHoleException {
                        return new UpnpIgdClient(timeoutMillis).discoverAll();
                    }
                });
        List<Future<ProbeResult>> probes = new ArrayList<Future<ProbeResult>>();

        try {
            for (final DefaultGatewayResolver.GatewayRoute route : routes) {
                probes.add(executor.submit(new Callable<ProbeResult>() {
                    public ProbeResult call() {
                        try {
                            boolean supported = PcpClient.probe(route.gateway, timeoutMillis);
                            return new ProbeResult(route, MappingProtocol.PCP, supported, null);
                        } catch (Exception ex) {
                            return new ProbeResult(route, MappingProtocol.PCP, false, null);
                        }
                    }
                }));
                probes.add(executor.submit(new Callable<ProbeResult>() {
                    public ProbeResult call() {
                        try {
                            InetAddress external = NatPmpClient.discoverExternalAddress(route.gateway, timeoutMillis);
                            return new ProbeResult(route, MappingProtocol.NAT_PMP, true, external);
                        } catch (Exception ex) {
                            return new ProbeResult(route, MappingProtocol.NAT_PMP, false, null);
                        }
                    }
                }));
            }

            try {
                List<UpnpIgdClient.Service> services =
                        upnpFuture.get(timeoutMillis * 2L + 750L, TimeUnit.MILLISECONDS);
                for (UpnpIgdClient.Service service : services) {
                    add(found, service.gatewayAddress, service.localAddress, service.interfaceName,
                            MappingProtocol.UPNP_IGD, null);
                }
            } catch (Exception ignored) {
                upnpFuture.cancel(true);
            }

            for (Future<ProbeResult> future : probes) {
                try {
                    ProbeResult result = future.get(timeoutMillis + 750L, TimeUnit.MILLISECONDS);
                    if (result.supported) {
                        add(found, result.route.gateway, result.route.local, result.route.interfaceName,
                                result.protocol, result.externalAddress);
                    }
                } catch (Exception ignored) {
                    future.cancel(true);
                }
            }
        } finally {
            executor.shutdownNow();
        }

        return toList(found);
    }

    private static void add(Map<String, MutableGateway> found, InetAddress gateway, InetAddress local,
            String interfaceName, MappingProtocol protocol, InetAddress externalAddress) {
        if (gateway == null) {
            return;
        }
        String key = gateway.getHostAddress() + "|" + (local == null ? "" : local.getHostAddress());
        MutableGateway item = found.get(key);
        if (item == null) {
            item = new MutableGateway(gateway, local, interfaceName);
            found.put(key, item);
        }
        item.protocols.add(protocol);
        if (item.externalAddress == null && externalAddress != null) {
            item.externalAddress = externalAddress;
        }
    }

    private static List<GatewayInfo> toList(Map<String, MutableGateway> found) {
        List<GatewayInfo> result = new ArrayList<GatewayInfo>();
        for (MutableGateway item : found.values()) {
            result.add(new GatewayInfo(item.gateway, item.local, item.interfaceName,
                    item.protocols, item.externalAddress));
        }
        return Collections.unmodifiableList(result);
    }

    private static final class MutableGateway {
        final InetAddress gateway;
        final InetAddress local;
        final String interfaceName;
        final Set<MappingProtocol> protocols = EnumSet.noneOf(MappingProtocol.class);
        InetAddress externalAddress;

        MutableGateway(InetAddress gateway, InetAddress local, String interfaceName) {
            this.gateway = gateway;
            this.local = local;
            this.interfaceName = interfaceName;
        }
    }

    private static final class ProbeResult {
        final DefaultGatewayResolver.GatewayRoute route;
        final MappingProtocol protocol;
        final boolean supported;
        final InetAddress externalAddress;

        ProbeResult(DefaultGatewayResolver.GatewayRoute route, MappingProtocol protocol,
                boolean supported, InetAddress externalAddress) {
            this.route = route;
            this.protocol = protocol;
            this.supported = supported;
            this.externalAddress = externalAddress;
        }
    }
}
