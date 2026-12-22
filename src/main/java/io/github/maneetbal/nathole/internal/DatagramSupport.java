package io.github.maneetbal.nathole.internal;

import io.github.maneetbal.nathole.NatHoleException;
import java.io.IOException;
import java.net.*;

final class DatagramSupport {
    private DatagramSupport() { }
    static byte[] exchange(InetAddress host, int port, byte[] request, int timeout) throws NatHoleException {
        try (DatagramSocket socket=new DatagramSocket()) {
            socket.setSoTimeout(timeout); socket.connect(host, port);
            socket.send(new DatagramPacket(request, request.length));
            byte[] buf=new byte[1024]; DatagramPacket p=new DatagramPacket(buf, buf.length); socket.receive(p);
            byte[] out=new byte[p.getLength()];
            System.arraycopy(p.getData(), p.getOffset(), out, 0, p.getLength()); return out;
        } catch (SocketTimeoutException ex) { throw new NatHoleException("Timed out waiting for gateway response", ex); }
        catch (IOException ex) { throw new NatHoleException("Gateway UDP exchange failed", ex); }
    }
    static int u16(byte[] b,int o) { return ((b[o]&255)<<8)|(b[o+1]&255); }
    static long u32(byte[] b,int o) { return ((long)(b[o]&255)<<24)|((long)(b[o+1]&255)<<16)|((long)(b[o+2]&255)<<8)|(long)(b[o+3]&255); }
    static void put16(byte[] b,int o,int v) { b[o]=(byte)(v>>>8); b[o+1]=(byte)v; }
    static void put32(byte[] b,int o,long v) { b[o]=(byte)(v>>>24); b[o+1]=(byte)(v>>>16); b[o+2]=(byte)(v>>>8); b[o+3]=(byte)v; }
    static void result(int code,String protocol) throws NatHoleException {
        if (code != 0) throw new NatHoleException(protocol + " gateway result code " + code);
    }
}
