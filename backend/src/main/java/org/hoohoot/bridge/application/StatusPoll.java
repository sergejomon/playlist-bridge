package org.hoohoot.bridge.application;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.LidarrAlbum;
import org.hoohoot.bridge.domain.LidarrClient;
import org.hoohoot.bridge.domain.LidarrCommand;
import org.hoohoot.bridge.domain.LidarrQueueItem;
import org.hoohoot.bridge.domain.LidarrState;

final class StatusPoll {

    private static final Duration NOT_FOUND_DELAY = Duration.ofMinutes(2);
    private static final Set<String> FAILED_COMMANDS = Set.of("failed", "aborted", "cancelled", "orphaned");
    private static final Set<AlbumRequestStatus> SETTLED = Set.of(
            AlbumRequestStatus.SEARCH_UNKNOWN, AlbumRequestStatus.NOT_FOUND, AlbumRequestStatus.FAILED);
    private static final String VANISHED = "The download left the Lidarr queue without all files";

    private record Target(String id, Integer commandId) {
    }

    private final Object monitor;
    private final Playlist playlist;
    private final LidarrClient lidarr;
    private final RunClock clock;

    StatusPoll(Object monitor, Playlist playlist, LidarrClient lidarr, RunClock clock) {
        this.monitor = monitor;
        this.playlist = playlist;
        this.lidarr = lidarr;
        this.clock = clock;
    }

    void run() {
        List<Target> targets = targets();
        if (targets.isEmpty()) {
            return;
        }
        List<LidarrQueueItem> queue;
        try {
            queue = lidarr.getQueue();
        } catch (RuntimeException e) {
            targets.forEach(target -> apply(target, draft -> draft.readError = LidarrState.errorText(e)));
            return;
        }
        for (Target target : targets) {
            try {
                Consumer<RequestDraft> changes = observe(current(target), queue);
                apply(target, changes.andThen(draft -> draft.readError = null));
            } catch (RuntimeException e) {
                apply(target, draft -> draft.readError = LidarrState.errorText(e));
            }
        }
    }

    private List<Target> targets() {
        synchronized (monitor) {
            return playlist.albumRequests.stream()
                    .filter(request -> request.step() == AlbumRequestStep.DONE
                            && request.lidarrAlbumId() != null
                            && request.status() != AlbumRequestStatus.COMPLETED
                            && request.status() != AlbumRequestStatus.NEEDS_APPROVAL)
                    .map(request -> new Target(request.musicbrainzId(), request.searchCommandId()))
                    .toList();
        }
    }

    private AlbumRequest current(Target target) {
        synchronized (monitor) {
            return playlist.request(target.id());
        }
    }

    private void apply(Target target, Consumer<RequestDraft> changes) {
        synchronized (monitor) {
            AlbumRequest request = playlist.request(target.id());
            if (request.step() == AlbumRequestStep.DONE && Objects.equals(request.searchCommandId(), target.commandId())) {
                playlist.put(RequestDraft.change(request, changes));
            }
        }
    }

    private Consumer<RequestDraft> observe(AlbumRequest request, List<LidarrQueueItem> queue) {
        LidarrAlbum album = lidarr.getAlbum(request.lidarrAlbumId());
        LidarrState.TrackCounts counts = LidarrState.trackCounts(album);
        Consumer<RequestDraft> counted = draft -> {
            draft.trackFileCount = counts.trackFileCount();
            draft.totalTrackCount = counts.totalTrackCount();
        };
        if (LidarrState.isComplete(album)) {
            return counted.andThen(draft -> {
                draft.status = AlbumRequestStatus.COMPLETED;
                draft.message = null;
            });
        }
        LidarrState.QueueOutcome queued = LidarrState.queueOutcome(queue, album.id()).orElse(null);
        if (queued != null) {
            return counted.andThen(draft -> {
                draft.status = queued.status();
                draft.message = queued.message();
                draft.seenInQueue = true;
            });
        }
        if (Boolean.TRUE.equals(request.seenInQueue())) {
            return counted.andThen(draft -> {
                draft.status = AlbumRequestStatus.NEEDS_ATTENTION;
                draft.message = VANISHED;
            });
        }
        if (SETTLED.contains(request.status()) || request.searchCommandId() == null) {
            return counted;
        }
        return counted.andThen(observeCommand(request, lidarr.getCommand(request.searchCommandId())));
    }

    private Consumer<RequestDraft> observeCommand(AlbumRequest request, LidarrCommand command) {
        String status = Objects.requireNonNullElse(command.status(), "");
        if (status.equals("queued") || status.equals("started")) {
            return draft -> draft.status = AlbumRequestStatus.SEARCHING;
        }
        if (FAILED_COMMANDS.contains(status)) {
            return draft -> {
                draft.status = AlbumRequestStatus.FAILED;
                draft.message = "The Lidarr search " + status;
            };
        }
        if (!status.equals("completed")) {
            return draft -> {
            };
        }
        Instant now = clock.now();
        Instant completedAt = Timestamps.parse(command.ended())
                .or(() -> Timestamps.parse(request.searchCompletedAt()))
                .orElse(now);
        boolean expired = Duration.between(completedAt, now).compareTo(NOT_FOUND_DELAY) >= 0;
        return draft -> {
            draft.searchCompletedAt = Timestamps.format(completedAt);
            draft.status = expired ? AlbumRequestStatus.NOT_FOUND : AlbumRequestStatus.SEARCHING;
        };
    }
}
