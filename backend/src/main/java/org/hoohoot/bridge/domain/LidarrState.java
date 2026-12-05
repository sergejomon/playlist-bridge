package org.hoohoot.bridge.domain;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class LidarrState {

    private static final Set<String> FAILED_STATES = Set.of("importBlocked", "importFailed", "downloadFailed");
    private static final Set<String> PROBLEM_STATUSES = Set.of("warning", "error");
    private static final Set<String> IMPORT_STATES = Set.of("importing", "importPending");

    private LidarrState() {
    }

    public record QueueOutcome(AlbumRequestStatus status, String message) {
    }

    public record TrackCounts(Integer trackFileCount, Integer totalTrackCount) {

        static final TrackCounts UNKNOWN = new TrackCounts(null, null);
    }

    public static boolean isComplete(LidarrAlbum album) {
        LidarrAlbumStatistics statistics = album.statistics();
        return statistics != null && statistics.totalTrackCount() > 0
                && statistics.trackFileCount() >= statistics.totalTrackCount();
    }

    public static TrackCounts trackCounts(LidarrAlbum album) {
        LidarrAlbumStatistics statistics = album.statistics();
        return statistics == null
                ? TrackCounts.UNKNOWN
                : new TrackCounts(statistics.trackFileCount(), statistics.totalTrackCount());
    }

    public static Optional<QueueOutcome> queueOutcome(List<LidarrQueueItem> queue, int albumId) {
        List<LidarrQueueItem> items = queue.stream()
                .filter(item -> item.albumId() != null && item.albumId() == albumId)
                .toList();
        if (items.isEmpty()) {
            return Optional.empty();
        }
        Optional<LidarrQueueItem> problem = items.stream().filter(LidarrState::isProblem).findFirst();
        if (problem.isPresent()) {
            return Optional.of(new QueueOutcome(AlbumRequestStatus.NEEDS_ATTENTION, queueMessage(problem.get())));
        }
        boolean importing = items.stream().anyMatch(item -> contains(IMPORT_STATES, item.trackedDownloadState()));
        return Optional.of(new QueueOutcome(
                importing ? AlbumRequestStatus.IMPORTING : AlbumRequestStatus.DOWNLOADING, null));
    }

    public static String errorText(Throwable error) {
        return Objects.requireNonNullElse(error.getMessage(), "Unknown error");
    }

    private static boolean contains(Set<String> values, String value) {
        return value != null && values.contains(value);
    }

    private static boolean isProblem(LidarrQueueItem item) {
        return contains(PROBLEM_STATUSES, item.trackedDownloadStatus())
                || contains(PROBLEM_STATUSES, item.status())
                || contains(FAILED_STATES, item.trackedDownloadState());
    }

    private static String queueMessage(LidarrQueueItem item) {
        String parts = Stream.concat(
                        Stream.of(item.errorMessage()),
                        Objects.requireNonNullElse(item.statusMessages(), List.<LidarrQueueItem.StatusMessage>of()).stream()
                                .flatMap(status -> Stream.concat(
                                        Stream.of(status.title()),
                                        Objects.requireNonNullElse(status.messages(), List.<String>of()).stream())))
                .filter(Text::present)
                .distinct()
                .collect(Collectors.joining("; "));
        return parts.isEmpty()
                ? "Lidarr reports a problem: " + Objects.requireNonNullElse(item.trackedDownloadState(), item.status())
                : parts;
    }
}
