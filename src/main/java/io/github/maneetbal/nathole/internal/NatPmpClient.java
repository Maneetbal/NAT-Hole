package io.github.maneetbal.nathole.internal;

import io.github.maneetbal.nathole.*;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;

public final class NatPmpClient {
    private final InetAddress gateway;
    private final int timeout;

    public NatPmpClient(InetAddress gateway, int timeout) {
        this.gateway = gateway;
        this.timeout = timeout;
    }

    /**
     * Sends the NAT-PMP public-address request. A null result means the gateway
     * answered with a valid non-success result and did not provide an address.
     */
    public static InetAddress discoverExternalAddress(InetAddress gateway, int timeout) throws NatHoleException {
        if (!(gateway instanceof Inet4Address)) {
            throw new NatHoleException("NAT-PMP requires an IPv4 gateway");
        }
        byte[] response = DatagramSupport.exchange(gateway, 5351, new byte[] { 0, 0 }, timeout);
        if (response.length < 12 || response[0] != 0 || (response[1] & 255) != 128) {
            throw new NatHoleException("Invalid NAT-PMP public-address response");
        }
        int resultCode = DatagramSupport.u16(response, 2);
        if (resultCode == 1) {
            throw new NatHoleException("Gateway does not support NAT-PMP version 0");
        }
        if (resultCode != 0) {
            return null;
        }
        byte[] address = new byte[] { response[8], response[9], response[10], response[11] };
        try {
            return InetAddress.getByAddress(address);
        } catch (UnknownHostException ex) {
            throw new NatHoleException("Invalid NAT-PMP external address", ex);
        }
    }

    public PortMappingResult map(PortMappingRequest request) throws NatHoleException {
        if (!(gateway instanceof Inet4Address)) {
            throw new NatHoleException("NAT-PMP requires an IPv4 gateway");
        }
        int opcode = request.getProtocol().getIpProtocolNumber() == 6 ? 1 : 2;
        byte[] response = DatagramSupport.exchange(gateway, 5351,
                packet(opcode, request.getInternalPort(), request.getExternalPort(), request.getLifetimeSeconds()),
                timeout);
        validate(response, opcode);
        return new PortMappingResult(MappingProtocol.NAT_PMP, request.getInternalPort(),
                DatagramSupport.u16(response, 10),
                (int) Math.min(Integer.MAX_VALUE, DatagramSupport.u32(response, 12)), null, null, gateway);
    }

    public void unmap(PortMappingRequest request, PortMappingResult mapping) throws NatHoleException {
        int opcode = request.getProtocol().getIpProtocolNumber() == 6 ? 1 : 2;
        validate(DatagramSupport.exchange(gateway, 5351,
                packet(opcode, request.getInternalPort(), mapping.getExternalPort(), 0), timeout), opcode);
    }

    private static byte[] packet(int opcode, int internal, int external, long lease) {
        byte[] bytes = new byte[12];
        bytes[1] = (byte) opcode;
        DatagramSupport.put16(bytes, 4, internal);
        DatagramSupport.put16(bytes, 6, external);
        DatagramSupport.put32(bytes, 8, lease);
        return bytes;
    }

    private static void validate(byte[] response, int opcode) throws NatHoleException {
        if (response.length < 16 || response[0] != 0 || (response[1] & 255) != 128 + opcode) {
            throw new NatHoleException("Invalid NAT-PMP response");
        }
        DatagramSupport.result(DatagramSupport.u16(response, 2), "NAT-PMP");
    }
}
