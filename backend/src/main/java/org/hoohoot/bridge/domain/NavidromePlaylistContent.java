package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record NavidromePlaylistContent(
        String id,
        String name,
        String owner,
        boolean readonly,
        List<NavidromeSong> songs) {
}
