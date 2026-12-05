package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Approvals(
        List<Integer> unmonitoredArtists,
        List<String> existingAlbums) {
}
