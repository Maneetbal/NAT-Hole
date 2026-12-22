package io.github.maneetbal.nathole.internal;

import io.github.maneetbal.nathole.*;
import java.net.*;
import java.security.SecureRandom;

public final class PcpClient {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final InetAddress gateway;
    private final int timeout;

    public PcpClient(InetAddress gateway, int timeout) {
        this.gateway = gateway;
        this.timeout = timeout;
    }

    /** Uses a PCP ANNOUNCE request to check whether the gateway speaks PCP v2. */
    public static boolean probe(InetAddress gateway, int timeout) throws NatHoleException {
        InetAddress local = DatagramSupport.localAddress(gateway, 5351);
        byte[] request = new byte[24];
        request[0] = 2;
        request[1] = 0;
        System.arraycopy(pcpAddress(local), 0, request, 8, 16);
        byte[] response = DatagramSupport.exchange(gateway, 5351, request, timeout);
        if (response.length < 24 || response[0] != 2 || (response[1] & 255) != 128) {
            throw new NatHoleException("Invalid PCP ANNOUNCE response");
        }
        int resultCode = response[3] & 255;
        return resultCode != 1 && resultCode != 4;
    }

    public PortMappingResult map(PortMappingRequest request, byte[] oldNonce) throws NatHoleException {
        byte[] nonce = oldNonce == null ? new byte[12] : oldNonce.clone();
        if (oldNonce == null) {
            RANDOM.nextBytes(nonce);
        }
        return parse(DatagramSupport.exchange(gateway, 5351,
                packet(request, nonce, request.getLifetimeSeconds()), timeout), request, nonce);
    }

    public void unmap(PortMappingRequest request, PortMappingResult mapping) throws NatHoleException {
        byte[] nonce = mapping.getNonce();
        if (nonce == null) {
            throw new NatHoleException("PCP nonce unavailable; cannot safely remove mapping");
        }
        parse(DatagramSupport.exchange(gateway, 5351, packet(request, nonce, 0), timeout), request, nonce);
    }

    private byte[] packet(PortMappingRequest request, byte[] nonce, long lease) throws NatHoleException {
        if (gateway.isMulticastAddress() || gateway.isAnyLocalAddress()) {
            throw new NatHoleException("PCP gateway must be unicast");
        }
        InetAddress local = DatagramSupport.localAddress(gateway, 5351);
        byte[] bytes = new byte[60];
        bytes[0] = 2;
        bytes[1] = 1;
        DatagramSupport.put32(bytes, 4, lease);
        System.arraycopy(pcpAddress(local), 0, bytes, 8, 16);
        System.arraycopy(nonce, 0, bytes, 24, 12);
        bytes[36] = (byte) request.getProtocol().getIpProtocolNumber();
        DatagramSupport.put16(bytes, 40, request.getInternalPort());
        DatagramSupport.put16(bytes, 42, request.getExternalPort());
        return bytes;
    }

    private static byte[] pcpAddress(InetAddress address) {
        byte[] raw = address.getAddress();
        if (raw.length == 16) {
            return raw;
        }
        byte[] mapped = new byte[16];
        mapped[10] = (byte) 255;
        mapped[11] = (byte) 255;
        System.arraycopy(raw, 0, mapped, 12, 4);
        return mapped;
    }

    private PortMappingResult parse(byte[] response, PortMappingRequest request, byte[] nonce)
            throws NatHoleException {
        if (response.length < 60 || response[0] != 2 || (response[1] & 128) == 0
                || (response[1] & 127) != 1) {
            throw new NatHoleException("Invalid PCP MAP response");
        }
        DatagramSupport.result(response[3] & 255, "PCP");
        for (int i = 0; i < 12; i++) {
            if (response[24 + i] != nonce[i]) {
                throw new NatHoleException("PCP nonce mismatch");
            }
        }
        int internalPort = DatagramSupport.u16(response, 40);
        int externalPort = DatagramSupport.u16(response, 42);
        long lease = DatagramSupport.u32(response, 4);
        byte[] address = new byte[16];
        System.arraycopy(response, 44, address, 0, 16);
        try {
            boolean ipv4Mapped = true;
            for (int i = 0; i < 10; i++) {
                if (address[i] != 0) {
                    ipv4Mapped = false;
                }
            }
            ipv4Mapped = ipv4Mapped && address[10] == (byte) 255 && address[11] == (byte) 255;
            InetAddress external;
            if (ipv4Mapped) {
                byte[] ipv4 = new byte[4];
                System.arraycopy(address, 12, ipv4, 0, 4);
                external = InetAddress.getByAddress(ipv4);
            } else {
                external = InetAddress.getByAddress(address);
            }
            return new PortMappingResult(MappingProtocol.PCP, internalPort, externalPort,
                    (int) Math.min(Integer.MAX_VALUE, lease), external, nonce, gateway);
        } catch (UnknownHostException ex) {
            throw new NatHoleException("Invalid PCP external address", ex);
        }
    }
}
