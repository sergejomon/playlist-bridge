package org.hoohoot.bridge.application;

public class BridgeException extends RuntimeException {

    private final int status;

    public BridgeException(String message, int status) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
