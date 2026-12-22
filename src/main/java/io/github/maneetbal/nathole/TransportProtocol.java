package io.github.maneetbal.nathole;
public enum TransportProtocol {
    TCP(6), UDP(17);
    private final int number;
    TransportProtocol(int number) { this.number = number; }
    public int getIpProtocolNumber() { return number; }
}
