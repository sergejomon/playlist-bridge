package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum SongState {
    @JsonProperty("found")
    FOUND,
    @JsonProperty("probable")
    PROBABLE,
    @JsonProperty("not_found")
    NOT_FOUND
}
