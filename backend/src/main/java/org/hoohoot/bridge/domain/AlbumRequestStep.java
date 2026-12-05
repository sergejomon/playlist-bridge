package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum AlbumRequestStep {
    @JsonProperty("queued")
    QUEUED,
    @JsonProperty("adding_artist")
    ADDING_ARTIST,
    @JsonProperty("waiting_for_artist")
    WAITING_FOR_ARTIST,
    @JsonProperty("monitoring")
    MONITORING,
    @JsonProperty("ready_to_search")
    READY_TO_SEARCH,
    @JsonProperty("searching")
    SEARCHING,
    @JsonProperty("done")
    DONE
}
