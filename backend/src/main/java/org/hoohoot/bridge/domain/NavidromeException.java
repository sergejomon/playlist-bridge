package org.hoohoot.bridge.domain;

public class NavidromeException extends RuntimeException {

    public enum Kind {
        NOT_APPLIED,
        UNKNOWN
    }

    private final Kind kind;
    private final boolean notFound;

    public NavidromeException(String message, Kind kind) {
        this(message, kind, false);
    }

    public NavidromeException(String message, Kind kind, boolean notFound) {
        super(message);
        this.kind = kind;
        this.notFound = notFound;
    }

    public Kind kind() {
        return kind;
    }

    public boolean notFound() {
        return notFound;
    }
}
