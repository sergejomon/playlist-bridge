package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum AlbumRequestStatus {
    @JsonProperty("pending")
    PENDING,
    @JsonProperty("adding_artist")
    ADDING_ARTIST,
    @JsonProperty("waiting_for_lidarr")
    WAITING_FOR_LIDARR,
    @JsonProperty("searching")
    SEARCHING,
    @JsonProperty("search_unknown")
    SEARCH_UNKNOWN,
    @JsonProperty("downloading")
    DOWNLOADING,
    @JsonProperty("importing")
    IMPORTING,
    @JsonProperty("needs_attention")
    NEEDS_ATTENTION,
    @JsonProperty("completed")
    COMPLETED,
    @JsonProperty("not_found")
    NOT_FOUND,
    @JsonProperty("failed")
    FAILED,
    @JsonProperty("needs_approval")
    NEEDS_APPROVAL
}
