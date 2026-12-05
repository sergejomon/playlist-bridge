package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonProperty;

public enum SearchMode {
    @JsonProperty("auto")
    AUTO,
    @JsonProperty("song")
    SONG,
    @JsonProperty("album")
    ALBUM,
    @JsonProperty("artist")
    ARTIST,
    @JsonProperty("mbid")
    MBID
}
