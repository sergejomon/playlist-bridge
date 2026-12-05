package org.hoohoot.bridge.application;

import org.hoohoot.bridge.domain.ConfirmSummary;

public class PlanConflictException extends BridgeException {

    private final transient ConfirmSummary summary;

    public PlanConflictException(String message, ConfirmSummary summary) {
        super(message, 409);
        this.summary = summary;
    }

    public ConfirmSummary summary() {
        return summary;
    }
}
