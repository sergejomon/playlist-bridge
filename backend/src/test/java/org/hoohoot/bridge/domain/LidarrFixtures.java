package org.hoohoot.bridge.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

public final class LidarrFixtures {

    private LidarrFixtures() {
    }

    public static LidarrMetadataProfile metadataProfile(int id, String name, String... primary) {
        return metadataProfile(id, name, List.of(primary), List.of());
    }

    public static LidarrMetadataProfile metadataProfile(int id, String name, List<String> primary, List<String> secondary) {
        List<String> primaryTypes = List.of("Album", "EP", "Single");
        List<String> secondaryTypes = List.of("Studio", "Live", "Compilation");
        return new LidarrMetadataProfile(id, name,
                IntStream.range(0, 3)
                        .mapToObj(i -> new LidarrMetadataProfile.PrimaryAlbumType(
                                new NamedId(i, primaryTypes.get(i)), primary.contains(primaryTypes.get(i))))
                        .toList(),
                IntStream.range(0, 3)
                        .mapToObj(i -> new LidarrMetadataProfile.SecondaryAlbumType(
                                new NamedId(i, secondaryTypes.get(i)),
                                secondaryTypes.get(i).equals("Studio") || secondary.contains(secondaryTypes.get(i))))
                        .toList(),
                List.of());
    }

    public static LidarrArtist artist(int id, String mbId) {
        return artist(id, mbId, "Name " + mbId, true);
    }

    public static LidarrArtist artist(int id, String mbId, String name, boolean monitored) {
        return new LidarrArtist(id, name, mbId, monitored, "none", 1, 1, "/music/" + mbId, "/music/", null, null);
    }

    public static LidarrAlbum album(int id, int artistId, String mbId) {
        return album(id, artistId, mbId, 0, false);
    }

    public static LidarrAlbum album(int id, int artistId, String mbId, int files) {
        return album(id, artistId, mbId, files, false);
    }

    public static LidarrAlbum album(int id, int artistId, String mbId, int files, boolean monitored) {
        return new LidarrAlbum(id, mbId, mbId, artistId, monitored, 1, null,
                new LidarrAlbumStatistics(files, monitored ? 10 : files, 10, 0, 0), null, null);
    }

    public static LidarrAlbum withArtist(LidarrAlbum album, LidarrArtist artist) {
        return new LidarrAlbum(album.id(), album.title(), album.foreignAlbumId(), album.artistId(), album.monitored(),
                album.profileId(), album.releaseDate(), album.statistics(), artist, album.releases());
    }

    public static LidarrQueueItem queueItem(int albumId) {
        return queueItem(albumId, null, null, null);
    }

    public static LidarrQueueItem queueItem(int albumId, String trackedDownloadState, String trackedDownloadStatus,
            String errorMessage) {
        List<LidarrQueueItem.StatusMessage> messages = errorMessage == null
                ? null
                : List.of(new LidarrQueueItem.StatusMessage("file", List.of("why")));
        return new LidarrQueueItem(albumId, null, albumId, "item", "downloading", 1, 1, null, null, null,
                trackedDownloadState, trackedDownloadStatus, messages, errorMessage);
    }

    public static AlbumCandidate candidate(String id) {
        return candidate(id, "ar-1");
    }

    public static AlbumCandidate candidate(String id, String artistMbId) {
        return candidate(id, artistMbId, "Artist " + artistMbId, "Album", null);
    }

    public static AlbumCandidate candidate(String id, String artistMbId, String artist, String type, List<String> secondary) {
        return new AlbumCandidate(id, "Album " + id, artist, artistMbId, null, type, secondary, null, List.of(), null);
    }

    public static AlbumGroup group(String id, AlbumCandidate chosen) {
        return new AlbumGroup(id, "Group " + id, "Artist", new ArrayList<>(),
                chosen == null ? new ArrayList<>() : new ArrayList<>(List.of(chosen)),
                chosen == null ? null : chosen.musicbrainzId(), null, null);
    }

    public static AlbumGroup with(AlbumGroup group, String selectedCandidateId, Boolean skipped) {
        return new AlbumGroup(group.spotifyAlbumId(), group.albumName(), group.artistName(), group.tracks(),
                group.candidates(), selectedCandidateId, skipped, group.lastSearch());
    }

    public static PlaylistSession session(List<AlbumGroup> groups) {
        return session(groups, List.of(), 3);
    }

    public static PlaylistSession session(List<AlbumGroup> groups, List<TrackMatch> matches, int metadataProfileId) {
        return new PlaylistSession("pl", "List", List.of(), null, matches, new ArrayList<>(groups), new ArrayList<>(),
                null, 1, 2, metadataProfileId, null, null);
    }
}
