package io.github.that1tg.nmpflib;

/** An NMPF discovery or mapping failure. */
public class NmpfException extends Exception {
    public NmpfException(String message) { super(message); }
    public NmpfException(String message, Throwable cause) { super(message, cause); }
}
