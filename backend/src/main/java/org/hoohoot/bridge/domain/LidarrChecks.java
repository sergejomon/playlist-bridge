package org.hoohoot.bridge.domain;

import java.util.ArrayList;
import java.util.List;

public final class LidarrChecks {

    private LidarrChecks() {
    }

    public static List<LidarrCheck> check(PlaylistSession session, LidarrClient lidarr) {
        List<LidarrQueueItem> queue = lidarr.getQueue();
        Memo<String, List<LidarrAlbum>> albumsOf = new Memo<>(mbId -> lidarr.getArtistByMbId(mbId)
                .map(artist -> lidarr.getAlbumsByArtist(artist.id()))
                .orElse(List.of()));
        List<LidarrCheck> checks = new ArrayList<>();
        for (AlbumGroup group : List.copyOf(session.albumGroups())) {
            group.candidates().stream()
                    .filter(candidate -> candidate.musicbrainzId().equals(group.selectedCandidateId()))
                    .findFirst()
                    .ifPresent(candidate -> checks.add(check(group.spotifyAlbumId(), candidate, lidarr, albumsOf, queue)));
        }
        return checks;
    }

    private static LidarrCheck check(String groupId, AlbumCandidate candidate, LidarrClient lidarr,
            Memo<String, List<LidarrAlbum>> albumsOf, List<LidarrQueueItem> queue) {
        String id = candidate.musicbrainzId();
        try {
            AlbumOwner owner = AlbumOwner.find(candidate, lidarr);
            if (owner.mbId() == null) {
                return new LidarrCheck(groupId, id, LidarrCheckState.UNKNOWN, null, null, owner.reason());
            }
            return albumsOf.apply(owner.mbId()).stream()
                    .filter(album -> id.equals(album.foreignAlbumId()))
                    .findFirst()
                    .map(album -> albumState(groupId, id, album, queue))
                    .orElseGet(() -> new LidarrCheck(groupId, id, LidarrCheckState.NOT_DOWNLOADED, null, null, null));
        } catch (RuntimeException e) {
            return new LidarrCheck(groupId, id, LidarrCheckState.UNKNOWN, null, null, LidarrState.errorText(e));
        }
    }

    private static LidarrCheck albumState(String groupId, String id, LidarrAlbum album, List<LidarrQueueItem> queue) {
        LidarrState.TrackCounts counts = LidarrState.trackCounts(album);
        Integer files = counts.trackFileCount();
        Integer total = counts.totalTrackCount();
        if (LidarrState.isComplete(album)) {
            return new LidarrCheck(groupId, id, LidarrCheckState.DOWNLOADED, files, total, null);
        }
        return LidarrState.queueOutcome(queue, album.id())
                .map(queued -> new LidarrCheck(groupId, id,
                        queued.status() == AlbumRequestStatus.NEEDS_ATTENTION
                                ? LidarrCheckState.PROBLEM
                                : LidarrCheckState.DOWNLOADING,
                        files, total, queued.message()))
                .orElseGet(() -> new LidarrCheck(groupId, id,
                        files != null && files > 0 ? LidarrCheckState.PARTIAL : LidarrCheckState.NOT_DOWNLOADED,
                        files, total, null));
    }
}
