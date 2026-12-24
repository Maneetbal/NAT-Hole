package io.github.that1tg.nmpflib;

import java.net.InetAddress;

/** Router-confirmed mapping details required to renew or remove a mapping. */
public final class PortMappingResult {
    private final MappingProtocol protocol;
    private final int internalPort, externalPort, lifetimeSeconds;
    private final InetAddress externalAddress, gatewayAddress;
    private final byte[] nonce;
    private final String upnpControlUrl, upnpServiceType;

    public PortMappingResult(MappingProtocol protocol, int internalPort, int externalPort, int lifetimeSeconds,
            InetAddress externalAddress, byte[] nonce, InetAddress gatewayAddress) {
        this(protocol, internalPort, externalPort, lifetimeSeconds, externalAddress, nonce, gatewayAddress, null, null);
    }

    public PortMappingResult(MappingProtocol protocol, int internalPort, int externalPort, int lifetimeSeconds,
            InetAddress externalAddress, byte[] nonce, InetAddress gatewayAddress,
            String upnpControlUrl, String upnpServiceType) {
        if ((upnpControlUrl == null) != (upnpServiceType == null))
            throw new IllegalArgumentException("UPnP control URL and service type must be supplied together");
        this.protocol=protocol; this.internalPort=internalPort; this.externalPort=externalPort;
        this.lifetimeSeconds=lifetimeSeconds; this.externalAddress=externalAddress;
        this.nonce=nonce == null ? null : nonce.clone(); this.gatewayAddress=gatewayAddress;
        this.upnpControlUrl=upnpControlUrl; this.upnpServiceType=upnpServiceType;
    }

    public MappingProtocol getProtocol() { return protocol; }
    public int getInternalPort() { return internalPort; }
    public int getExternalPort() { return externalPort; }
    public int getLifetimeSeconds() { return lifetimeSeconds; }
    public InetAddress getExternalAddress() { return externalAddress; }
    public byte[] getNonce() { return nonce == null ? null : nonce.clone(); }
    public InetAddress getGatewayAddress() { return gatewayAddress; }
    public String getUpnpControlUrl() { return upnpControlUrl; }
    public String getUpnpServiceType() { return upnpServiceType; }
}
