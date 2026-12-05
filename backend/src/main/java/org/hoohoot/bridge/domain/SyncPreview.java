package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SyncPreview(
        String previewId,
        SyncMode mode,
        String playlistId,
        String playlistName,
        List<PreviewSong> toAdd,
        List<PreviewSong> toRemove,
        List<PreviewSong> toKeep,
        int addCount,
        int removeCount,
        int keepCount,
        int shrinkCount,
        boolean orderChanged,
        List<PreviewSong> manualRemovals,
        List<SpotifyTrack> missingTracks,
        List<SpotifyTrack> undecidedTracks,
        List<SyncApproval> requiredApprovals,
        String blocked,
        List<String> warnings) {
}
