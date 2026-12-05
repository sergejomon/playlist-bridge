package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum SyncMode {
    @JsonProperty("create")
    CREATE,
    @JsonProperty("update")
    UPDATE
}
