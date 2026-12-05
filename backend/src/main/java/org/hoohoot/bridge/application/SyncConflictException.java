package org.hoohoot.bridge.application;

import org.hoohoot.bridge.domain.SyncPreview;

public class SyncConflictException extends BridgeException {

    private final transient SyncPreview preview;

    public SyncConflictException(String message, SyncPreview preview) {
        super(message, 409);
        this.preview = preview;
    }

    public SyncPreview preview() {
        return preview;
    }
}
