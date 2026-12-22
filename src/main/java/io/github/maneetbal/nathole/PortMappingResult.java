package io.github.maneetbal.nathole;
import java.net.InetAddress;

/** Router-confirmed mapping details. */
public final class PortMappingResult {
    private final MappingProtocol protocol;
    private final int internalPort, externalPort, lifetimeSeconds;
    private final InetAddress externalAddress;
    private final byte[] nonce;
    /** Internal protocol result constructor; public for the protocol adapter package. */
    public PortMappingResult(MappingProtocol p, int i, int e, int l, InetAddress a, byte[] n) {
        protocol=p; internalPort=i; externalPort=e; lifetimeSeconds=l; externalAddress=a;
        nonce=n == null ? null : n.clone();
    }
    public MappingProtocol getProtocol() { return protocol; }
    public int getInternalPort() { return internalPort; }
    public int getExternalPort() { return externalPort; }
    public int getLifetimeSeconds() { return lifetimeSeconds; }
    public InetAddress getExternalAddress() { return externalAddress; }
    /** Returns a defensive copy of the PCP nonce, or null for non-PCP mappings. */
    public byte[] getNonce() { return nonce == null ? null : nonce.clone(); }
}
