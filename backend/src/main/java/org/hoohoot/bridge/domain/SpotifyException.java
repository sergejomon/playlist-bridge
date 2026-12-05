package org.hoohoot.bridge.domain;

public class SpotifyException extends RuntimeException {

    private final int status;

    public SpotifyException(String message, int status) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
