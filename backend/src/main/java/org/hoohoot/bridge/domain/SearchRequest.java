package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SearchRequest(
        SearchMode mode,
        String trackId,
        String artist,
        String title,
        String album,
        String mbid) {
}
