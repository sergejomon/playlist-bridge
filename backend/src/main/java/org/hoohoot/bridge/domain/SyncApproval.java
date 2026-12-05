package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum SyncApproval {
    @JsonProperty("recreate")
    RECREATE,
    @JsonProperty("shrink")
    SHRINK,
    @JsonProperty("removeManual")
    REMOVE_MANUAL,
    @JsonProperty("createAnyway")
    CREATE_ANYWAY
}
