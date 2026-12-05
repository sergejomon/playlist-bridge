package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrQueueItem(
        int id,
        Integer artistId,
        Integer albumId,
        String title,
        String status,
        double size,
        double sizeleft,
        String timeleft,
        String estimatedCompletionTime,
        LidarrAlbum album,
        String trackedDownloadState,
        String trackedDownloadStatus,
        List<StatusMessage> statusMessages,
        String errorMessage) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StatusMessage(
            String title,
            List<String> messages) {
    }
}
