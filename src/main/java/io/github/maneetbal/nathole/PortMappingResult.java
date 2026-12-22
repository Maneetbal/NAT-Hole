package io.github.maneetbal.nathole;

import java.net.InetAddress;

/** Router-confirmed mapping details. */
public final class PortMappingResult {
    private final MappingProtocol protocol;
    private final int internalPort;
    private final int externalPort;
    private final int lifetimeSeconds;
    private final InetAddress externalAddress;
    private final byte[] nonce;
    private final InetAddress gatewayAddress;

    /** Retained for source compatibility with earlier NAT-Hole releases. */
    public PortMappingResult(MappingProtocol protocol, int internalPort, int externalPort, int lifetimeSeconds,
            InetAddress externalAddress, byte[] nonce) {
        this(protocol, internalPort, externalPort, lifetimeSeconds, externalAddress, nonce, null);
    }

    public PortMappingResult(MappingProtocol protocol, int internalPort, int externalPort, int lifetimeSeconds,
            InetAddress externalAddress, byte[] nonce, InetAddress gatewayAddress) {
        this.protocol = protocol;
        this.internalPort = internalPort;
        this.externalPort = externalPort;
        this.lifetimeSeconds = lifetimeSeconds;
        this.externalAddress = externalAddress;
        this.nonce = nonce == null ? null : nonce.clone();
        this.gatewayAddress = gatewayAddress;
    }

    public MappingProtocol getProtocol() { return protocol; }
    public int getInternalPort() { return internalPort; }
    public int getExternalPort() { return externalPort; }
    public int getLifetimeSeconds() { return lifetimeSeconds; }
    public InetAddress getExternalAddress() { return externalAddress; }

    /** Returns a defensive copy of the PCP nonce, or null for non-PCP mappings. */
    public byte[] getNonce() { return nonce == null ? null : nonce.clone(); }

    /** Gateway that created the mapping; available for automatically discovered PCP/NAT-PMP mappings. */
    public InetAddress getGatewayAddress() { return gatewayAddress; }
}
