package io.github.maneetbal.iupnp;

import java.net.InetAddress;

/** Router-confirmed mapping details, including the gateway needed for cleanup. */
public final class PortMappingResult {
    private final MappingProtocol protocol;
    private final int internalPort, externalPort, lifetimeSeconds;
    private final InetAddress externalAddress, gatewayAddress;
    private final byte[] nonce;

    public PortMappingResult(MappingProtocol protocol, int internalPort, int externalPort, int lifetimeSeconds,
            InetAddress externalAddress, byte[] nonce, InetAddress gatewayAddress) {
        this.protocol=protocol; this.internalPort=internalPort; this.externalPort=externalPort;
        this.lifetimeSeconds=lifetimeSeconds; this.externalAddress=externalAddress;
        this.nonce=nonce == null ? null : nonce.clone(); this.gatewayAddress=gatewayAddress;
    }
    public MappingProtocol getProtocol() { return protocol; }
    public int getInternalPort() { return internalPort; }
    public int getExternalPort() { return externalPort; }
    public int getLifetimeSeconds() { return lifetimeSeconds; }
    public InetAddress getExternalAddress() { return externalAddress; }
    public byte[] getNonce() { return nonce == null ? null : nonce.clone(); }
    public InetAddress getGatewayAddress() { return gatewayAddress; }
}
