package org.hoohoot.bridge.application;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.Lock;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.LidarrAlbum;
import org.hoohoot.bridge.domain.LidarrArtist;
import org.hoohoot.bridge.domain.LidarrClient;
import org.hoohoot.bridge.domain.LidarrCommand;
import org.hoohoot.bridge.domain.LidarrException;
import org.hoohoot.bridge.domain.LidarrNewArtist;
import org.hoohoot.bridge.domain.LidarrOptionIds;
import org.hoohoot.bridge.domain.LidarrQueueItem;
import org.hoohoot.bridge.domain.LidarrState;

final class RequestRun {

    private static final Duration WAIT_INTERVAL = Duration.ofSeconds(5);
    static final Duration WAIT_LIMIT = Duration.ofMinutes(10);
    private static final String NEEDS_APPROVAL = "Lidarr changed. Confirm again and approve this album.";
    private static final String ADD_UNKNOWN = "The result of adding this artist is unknown. Resume to check again.";

    private static final class SaveFailure extends RuntimeException {
        SaveFailure(Throwable cause) {
            super("Progress could not be saved: " + LidarrState.errorText(cause), cause);
        }
    }

    private final Object monitor;
    private final Playlist playlist;
    private final LidarrClient lidarr;
    private final Lock lidarrWrites;
    private final ArtistAdds artistAdds;
    private final RunClock clock;
    private final Runnable save;
    private final Set<String> unknownAdds = new HashSet<>();

    RequestRun(Object monitor, Playlist playlist, LidarrClient lidarr, Lock lidarrWrites, ArtistAdds artistAdds,
            RunClock clock, Runnable save) {
        this.monitor = monitor;
        this.playlist = playlist;
        this.lidarr = lidarr;
        this.lidarrWrites = lidarrWrites;
        this.artistAdds = artistAdds;
        this.clock = clock;
        this.save = save;
    }

    String run(List<String> ids) {
        List<String> selected = resumable(ids);
        for (String id : selected) {
            try {
                change(id, draft -> draft.message = null);
                try {
                    process(id);
                } catch (RuntimeException e) {
                    if (isFatal(e)) {
                        throw e;
                    }
                    update(id, draft -> draft.message = LidarrState.errorText(e));
                }
            } catch (RuntimeException e) {
                return stop(selected, e);
            }
        }
        return null;
    }

    private String stop(List<String> selected, RuntimeException cause) {
        String reason = "Stopped: " + LidarrState.errorText(cause);
        synchronized (monitor) {
            resumable(selected).forEach(id -> change(id, draft -> draft.message = reason));
            if (!(cause instanceof SaveFailure)) {
                try {
                    commit();
                } catch (SaveFailure e) {
                    return reason + ". " + e.getMessage();
                }
            }
        }
        return reason;
    }

    private List<String> resumable(List<String> ids) {
        synchronized (monitor) {
            return playlist.albumRequests.stream()
                    .filter(request -> ids.contains(request.musicbrainzId()) && AlbumRequests.isResumable(request))
                    .map(AlbumRequest::musicbrainzId)
                    .toList();
        }
    }

    private AlbumRequest current(String id) {
        synchronized (monitor) {
            return playlist.request(id);
        }
    }

    private void change(String id, Consumer<RequestDraft> changes) {
        synchronized (monitor) {
            playlist.put(RequestDraft.change(playlist.request(id), changes));
        }
    }

    private void commit() {
        try {
            save.run();
        } catch (RuntimeException e) {
            throw new SaveFailure(e);
        }
    }

    private AlbumRequest commitBeforeWrite(String id, Consumer<RequestDraft> changes) {
        synchronized (monitor) {
            AlbumRequest previous = playlist.request(id);
            change(id, changes.andThen(draft -> draft.message = null));
            try {
                commit();
            } catch (SaveFailure e) {
                playlist.put(previous);
                throw e;
            }
            return previous;
        }
    }

    private void restore(AlbumRequest previous) {
        synchronized (monitor) {
            playlist.put(previous);
        }
    }

    private void update(String id, Consumer<RequestDraft> changes) {
        synchronized (monitor) {
            change(id, changes);
            commit();
        }
    }

    private void finish(String id, AlbumRequestStatus status, Consumer<RequestDraft> changes) {
        update(id, draft -> {
            draft.message = null;
            draft.status = status;
            changes.accept(draft);
            draft.step = AlbumRequestStep.DONE;
        });
    }

    private void finish(String id, AlbumRequestStatus status, String message) {
        finish(id, status, draft -> draft.message = message);
    }

    private static LidarrException.Kind kind(RuntimeException e) {
        return e instanceof LidarrException failure ? failure.kind() : LidarrException.Kind.UNKNOWN;
    }

    private static boolean isFatal(RuntimeException e) {
        return e instanceof SaveFailure || kind(e) == LidarrException.Kind.AUTHENTICATION;
    }

    private <T> T writingToLidarr(Supplier<T> action) {
        lidarrWrites.lock();
        try {
            return action.get();
        } finally {
            lidarrWrites.unlock();
        }
    }

    private boolean addedHere(String artistMbId) {
        synchronized (monitor) {
            return playlist.albumRequests.stream()
                    .anyMatch(request -> request.artistMbId().equals(artistMbId)
                            && Boolean.TRUE.equals(request.artistAdded()));
        }
    }

    private boolean addedRecently(String artistMbId) {
        return addedHere(artistMbId) || artistAdds.isRecent(artistMbId, clock.now());
    }

    private void process(String id) {
        AlbumRequest request = current(id);
        Optional<LidarrArtist> known = lidarr.getArtistByMbId(request.artistMbId());
        Optional<LidarrArtist> artist;
        if (known.isPresent()) {
            artist = Optional.of(adopt(id, known.get()));
        } else if (request.addArtist() == null) {
            finish(id, AlbumRequestStatus.NEEDS_APPROVAL, NEEDS_APPROVAL);
            return;
        } else if (unknownAdds.contains(request.artistMbId())) {
            update(id, draft -> draft.message = ADD_UNKNOWN);
            return;
        } else {
            artist = writingToLidarr(() -> lidarr.getArtistByMbId(request.artistMbId())
                    .map(added -> Optional.of(adopt(id, added)))
                    .orElseGet(() -> addUnlessUnknownElsewhere(id, request)));
        }
        if (artist.isEmpty()) {
            return;
        }
        int artistId = artist.get().id();
        change(id, draft -> draft.lidarrArtistId = artistId);
        waitForAlbum(id, artistId).ifPresent(ready -> writingToLidarr(() -> {
            requestAlbum(id, ready);
            return null;
        }));
    }

    private LidarrArtist adopt(String id, LidarrArtist artist) {
        if (current(id).step() == AlbumRequestStep.ADDING_ARTIST) {
            markAdded(id, artist.id());
        }
        return artist;
    }

    private void markAdded(String id, int artistId) {
        artistAdds.added(current(id).artistMbId(), monitor, clock.now());
        update(id, draft -> {
            draft.artistAdded = true;
            draft.lidarrArtistId = artistId;
            draft.step = AlbumRequestStep.WAITING_FOR_ARTIST;
            draft.status = AlbumRequestStatus.WAITING_FOR_LIDARR;
        });
    }

    private Optional<LidarrArtist> addUnlessUnknownElsewhere(String id, AlbumRequest request) {
        if (artistAdds.isUnknownElsewhere(request.artistMbId(), monitor, clock.now())) {
            update(id, draft -> draft.message = ADD_UNKNOWN);
            return Optional.empty();
        }
        return addArtist(id, request.addArtist());
    }

    private void rememberUnknown(String artistMbId) {
        unknownAdds.add(artistMbId);
        artistAdds.unknown(artistMbId, monitor, clock.now());
    }

    private Optional<LidarrArtist> addArtist(String id, LidarrOptionIds options) {
        AlbumRequest previous = commitBeforeWrite(id, draft -> {
            draft.step = AlbumRequestStep.ADDING_ARTIST;
            draft.status = AlbumRequestStatus.ADDING_ARTIST;
        });
        String artistMbId = previous.artistMbId();
        LidarrArtist artist;
        try {
            artist = lidarr.addArtist(new LidarrNewArtist(artistMbId, previous.artistName(), options.rootFolderPath(),
                    options.qualityProfileId(), options.metadataProfileId()));
        } catch (RuntimeException e) {
            if (kind(e) == LidarrException.Kind.AUTHENTICATION) {
                restore(previous);
                throw e;
            }
            if (kind(e) == LidarrException.Kind.NOT_APPLIED) {
                finish(id, AlbumRequestStatus.FAILED, LidarrState.errorText(e));
                return Optional.empty();
            }
            rememberUnknown(artistMbId);
            artist = lidarr.getArtistByMbId(artistMbId).orElse(null);
            if (artist == null) {
                update(id, draft -> draft.message = LidarrState.errorText(e) + ". Resume to check again.");
                return Optional.empty();
            }
        }
        if (artist == null || artist.id() <= 0) {
            rememberUnknown(artistMbId);
            update(id, draft -> draft.message = "Lidarr did not return the new artist. Resume to check again.");
            return Optional.empty();
        }
        unknownAdds.remove(artistMbId);
        markAdded(id, artist.id());
        return Optional.of(artist);
    }

    private Optional<LidarrAlbum> findAlbum(int artistId, String foreignAlbumId) {
        return lidarr.getAlbumsByArtist(artistId).stream()
                .filter(album -> foreignAlbumId.equals(album.foreignAlbumId()))
                .findFirst();
    }

    private Optional<LidarrArtist> waitForAlbum(String id, int artistId) {
        String artistMbId = current(id).artistMbId();
        boolean isNew = addedRecently(artistMbId);
        Instant deadline = clock.now().plus(WAIT_LIMIT);
        long attempts = WAIT_LIMIT.dividedBy(WAIT_INTERVAL);
        for (int attempt = 0; ; attempt++) {
            String problem = null;
            try {
                LidarrArtist artist = lidarr.getArtist(artistId);
                if (artist.addOptions() == null) {
                    if (findAlbum(artistId, id).isPresent()) {
                        return Optional.of(artist);
                    }
                    isNew = isNew || addedRecently(artistMbId);
                    if (!isNew) {
                        finish(id, AlbumRequestStatus.FAILED, "Lidarr does not list this album for the artist");
                        return Optional.empty();
                    }
                }
            } catch (RuntimeException e) {
                if (isFatal(e)) {
                    throw e;
                }
                problem = LidarrState.errorText(e);
            }
            if (attempt >= attempts || !clock.now().isBefore(deadline)) {
                String message = Objects.requireNonNullElse(problem, "Lidarr is still preparing the artist. Resume later.");
                update(id, draft -> {
                    draft.status = AlbumRequestStatus.WAITING_FOR_LIDARR;
                    draft.step = AlbumRequestStep.WAITING_FOR_ARTIST;
                    draft.message = message;
                });
                return Optional.empty();
            }
            if (attempt == 0) {
                update(id, draft -> {
                    draft.status = AlbumRequestStatus.WAITING_FOR_LIDARR;
                    if (draft.step == AlbumRequestStep.QUEUED) {
                        draft.step = AlbumRequestStep.WAITING_FOR_ARTIST;
                    }
                    draft.message = null;
                });
            }
            clock.pause(WAIT_INTERVAL);
        }
    }

    private void requestAlbum(String id, LidarrArtist artist) {
        List<LidarrQueueItem> queue = lidarr.getQueue();
        LidarrAlbum album = findAlbum(artist.id(), id).orElse(null);
        if (album == null) {
            update(id, draft -> draft.message = "The album disappeared from Lidarr. Resume to check again.");
            return;
        }
        LidarrState.TrackCounts counts = LidarrState.trackCounts(album);
        change(id, draft -> {
            draft.lidarrAlbumId = album.id();
            draft.trackFileCount = counts.trackFileCount();
            draft.totalTrackCount = counts.totalTrackCount();
        });
        if (LidarrState.isComplete(album)) {
            finish(id, AlbumRequestStatus.COMPLETED, (String) null);
            return;
        }
        LidarrState.QueueOutcome queued = LidarrState.queueOutcome(queue, album.id()).orElse(null);
        if (queued != null) {
            finish(id, queued.status(), draft -> {
                draft.message = queued.message();
                draft.seenInQueue = true;
            });
            return;
        }
        AlbumRequest request = current(id);
        boolean ownArtist = request.addArtist() != null && addedHere(request.artistMbId());
        boolean artistRefused = !artist.monitored() && !ownArtist
                && !Objects.equals(request.approvedArtistId(), artist.id());
        boolean albumRefused = album.monitored() && !Boolean.TRUE.equals(request.monitorStarted())
                && !Boolean.TRUE.equals(request.approvedExisting());
        if (artistRefused || albumRefused) {
            finish(id, AlbumRequestStatus.NEEDS_APPROVAL, NEEDS_APPROVAL);
            return;
        }
        if (!album.monitored() && !monitorAlbum(id, album.id())) {
            return;
        }
        searchAlbum(id, album.id());
    }

    private boolean monitorAlbum(String id, int albumId) {
        AlbumRequest previous = commitBeforeWrite(id, draft -> {
            draft.step = AlbumRequestStep.MONITORING;
            draft.status = AlbumRequestStatus.PENDING;
            draft.monitorStarted = true;
        });
        RuntimeException failure = null;
        try {
            lidarr.setAlbumMonitored(List.of(albumId), true);
        } catch (RuntimeException e) {
            if (kind(e) == LidarrException.Kind.AUTHENTICATION) {
                restore(previous);
                throw e;
            }
            if (kind(e) == LidarrException.Kind.NOT_APPLIED) {
                finish(id, AlbumRequestStatus.FAILED, draft -> {
                    draft.monitorStarted = previous.monitorStarted();
                    draft.message = LidarrState.errorText(e);
                });
                return false;
            }
            failure = e;
        }
        if (lidarr.getAlbum(albumId).monitored()) {
            update(id, draft -> draft.step = AlbumRequestStep.READY_TO_SEARCH);
            return true;
        }
        if (failure != null) {
            String message = LidarrState.errorText(failure) + ". Resume to try again.";
            update(id, draft -> draft.message = message);
            return false;
        }
        finish(id, AlbumRequestStatus.FAILED, "Lidarr did not monitor the album");
        return false;
    }

    private void searchAlbum(String id, int albumId) {
        AlbumRequest previous = commitBeforeWrite(id, draft -> {
            draft.step = AlbumRequestStep.SEARCHING;
            draft.status = AlbumRequestStatus.SEARCHING;
        });
        LidarrCommand command;
        try {
            command = lidarr.searchAlbums(List.of(albumId));
        } catch (RuntimeException e) {
            if (kind(e) == LidarrException.Kind.AUTHENTICATION) {
                restore(previous);
                throw e;
            }
            if (kind(e) == LidarrException.Kind.NOT_APPLIED) {
                finish(id, AlbumRequestStatus.FAILED, LidarrState.errorText(e));
                return;
            }
            finish(id, AlbumRequestStatus.SEARCH_UNKNOWN,
                    LidarrState.errorText(e) + ". " + AlbumRequests.searchUnknown());
            return;
        }
        if (command == null || command.id() <= 0) {
            finish(id, AlbumRequestStatus.SEARCH_UNKNOWN, AlbumRequests.searchUnknown());
            return;
        }
        finish(id, AlbumRequestStatus.SEARCHING, draft -> draft.searchCommandId = command.id());
    }
}
