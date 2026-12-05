package org.hoohoot.bridge.application;

import java.util.ArrayList;
import java.util.List;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.hoohoot.bridge.domain.TrackMatch;

final class Playlist {

    final String id;
    final String name;
    final List<SpotifyTrack> tracks;
    final Integer skippedCount;
    List<TrackMatch> matches;
    List<AlbumGroup> albumGroups;
    List<AlbumRequest> albumRequests;
    String navidromePlaylistId;
    Integer lidarrRootFolderId;
    Integer lidarrQualityProfileId;
    Integer lidarrMetadataProfileId;
    String confirmedAt;
    List<String> awaitingGroupIds;
    int revision;
    String runError;

    Playlist(PlaylistSession session) {
        id = session.spotifyPlaylistId();
        name = session.spotifyPlaylistName();
        tracks = List.copyOf(session.tracks());
        skippedCount = session.skippedCount();
        matches = new ArrayList<>(session.matches());
        albumGroups = new ArrayList<>(session.albumGroups());
        albumRequests = new ArrayList<>(session.albumRequests());
        navidromePlaylistId = session.navidromePlaylistId();
        lidarrRootFolderId = session.lidarrRootFolderId();
        lidarrQualityProfileId = session.lidarrQualityProfileId();
        lidarrMetadataProfileId = session.lidarrMetadataProfileId();
        confirmedAt = session.confirmedAt();
        awaitingGroupIds = session.awaitingGroupIds();
    }

    PlaylistSession snapshot() {
        return new PlaylistSession(id, name, tracks, skippedCount, List.copyOf(matches), List.copyOf(albumGroups),
                List.copyOf(albumRequests), navidromePlaylistId, lidarrRootFolderId, lidarrQualityProfileId,
                lidarrMetadataProfileId, confirmedAt,
                awaitingGroupIds == null ? null : List.copyOf(awaitingGroupIds));
    }

    AlbumRequest request(String musicbrainzId) {
        return albumRequests.stream()
                .filter(request -> request.musicbrainzId().equals(musicbrainzId))
                .findFirst()
                .orElseThrow();
    }

    void put(AlbumRequest changed) {
        albumRequests.replaceAll(request -> request.musicbrainzId().equals(changed.musicbrainzId()) ? changed : request);
    }

    void put(AlbumGroup changed) {
        albumGroups.replaceAll(group -> group.spotifyAlbumId().equals(changed.spotifyAlbumId()) ? changed : group);
    }
}
