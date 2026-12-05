package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum PlanAction {
    @JsonProperty("already_complete")
    ALREADY_COMPLETE,
    @JsonProperty("already_downloading")
    ALREADY_DOWNLOADING,
    @JsonProperty("search_existing")
    SEARCH_EXISTING,
    @JsonProperty("add_artist_and_search")
    ADD_ARTIST_AND_SEARCH,
    @JsonProperty("blocked")
    BLOCKED
}
