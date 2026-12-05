package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record NavidromePlaylist(
        String id,
        String name,
        String owner,
        boolean readonly) {
}
