package io.github.maneetbal.iupnp.internal;

import io.github.maneetbal.iupnp.IupnpException;
import java.io.IOException;
import java.net.*;

final class DatagramSupport {
    private DatagramSupport() {}

    static byte[] exchange(InetAddress host, byte[] request, int timeout) throws IupnpException {
        try (DatagramSocket socket=new DatagramSocket()) {
            socket.setSoTimeout(timeout); socket.connect(host, 5351);
            socket.send(new DatagramPacket(request, request.length));
            byte[] data=new byte[1024];
            DatagramPacket packet=new DatagramPacket(data, data.length);
            socket.receive(packet);
            byte[] result=new byte[packet.getLength()];
            System.arraycopy(data, packet.getOffset(), result, 0, result.length);
            return result;
        } catch (SocketTimeoutException e) {
            throw new IupnpException("Timed out waiting for gateway response", e);
        } catch (IOException e) {
            throw new IupnpException("Gateway UDP exchange failed", e);
        }
    }

    static InetAddress localAddress(InetAddress gateway) throws IupnpException {
        try (DatagramSocket socket=new DatagramSocket()) {
            socket.connect(gateway, 5351);
            InetAddress local=socket.getLocalAddress();
            if (local == null || local.isAnyLocalAddress()) throw new IOException("No route");
            return local;
        } catch (IOException e) {
            throw new IupnpException("Could not determine the local gateway-facing address", e);
        }
    }
    static int u16(byte[] b,int i) { return (b[i]&255)<<8 | b[i+1]&255; }
    static long u32(byte[] b,int i) {
        return (long)(b[i]&255)<<24 | (long)(b[i+1]&255)<<16 | (long)(b[i+2]&255)<<8 | b[i+3]&255L;
    }
    static void put16(byte[] b,int i,int n) { b[i]=(byte)(n>>>8); b[i+1]=(byte)n; }
    static void put32(byte[] b,int i,long n) {
        b[i]=(byte)(n>>>24); b[i+1]=(byte)(n>>>16); b[i+2]=(byte)(n>>>8); b[i+3]=(byte)n;
    }
    static void result(int code,String name) throws IupnpException {
        if (code != 0) throw new IupnpException(name + " gateway result code " + code);
    }
}
