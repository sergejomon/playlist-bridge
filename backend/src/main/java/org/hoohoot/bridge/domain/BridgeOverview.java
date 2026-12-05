package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record BridgeOverview(
        String playlistId,
        String playlistName,
        boolean active,
        boolean busy,
        int trackCount,
        int matchedCount,
        int openAlbumCount,
        int requestCount,
        int completedCount,
        int attentionCount,
        boolean synced) {
}
