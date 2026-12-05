package org.hoohoot.bridge.domain;

public class LidarrException extends RuntimeException {

    public enum Kind {
        NOT_APPLIED,
        UNKNOWN,
        AUTHENTICATION
    }

    private final Kind kind;

    public LidarrException(String message, Kind kind) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
