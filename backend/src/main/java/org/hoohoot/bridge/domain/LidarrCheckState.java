package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum LidarrCheckState {
    @JsonProperty("downloaded")
    DOWNLOADED,
    @JsonProperty("downloading")
    DOWNLOADING,
    @JsonProperty("problem")
    PROBLEM,
    @JsonProperty("partial")
    PARTIAL,
    @JsonProperty("not_downloaded")
    NOT_DOWNLOADED,
    @JsonProperty("unknown")
    UNKNOWN
}
