package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TrackMatch(
        int position,
        SpotifyTrack spotifyTrack,
        NavidromeSong navidromeMatch,
        Confidence confidence,
        MatchMethod matchMethod,
        NavidromeSong closest,
        Boolean doubtful,
        Boolean userAccepted) {

    public enum Confidence {
        @JsonProperty("exact")
        EXACT,
        @JsonProperty("high")
        HIGH,
        @JsonProperty("low")
        LOW,
        @JsonProperty("none")
        NONE
    }

    public enum MatchMethod {
        @JsonProperty("isrc")
        ISRC,
        @JsonProperty("title-artist")
        TITLE_ARTIST,
        @JsonProperty("title-album")
        TITLE_ALBUM
    }
}
