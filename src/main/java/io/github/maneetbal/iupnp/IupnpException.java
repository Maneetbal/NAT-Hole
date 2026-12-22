package io.github.maneetbal.iupnp;

/** An iUPnP discovery or mapping failure. */
public class IupnpException extends Exception {
    public IupnpException(String message) { super(message); }
    public IupnpException(String message, Throwable cause) { super(message, cause); }
}
