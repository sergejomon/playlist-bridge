package org.hoohoot.bridge.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AlbumGroups {

    private AlbumGroups() {
    }

    public static List<AlbumGroup> build(List<TrackMatch> matches, List<AlbumGroup> previous) {
        Map<String, List<TrackMatch>> grouped = new LinkedHashMap<>();
        for (TrackMatch match : matches) {
            if (match.confidence() != TrackMatch.Confidence.NONE && !Matching.isRejected(match)) {
                continue;
            }
            grouped.computeIfAbsent(key(match.spotifyTrack()), key -> new ArrayList<>()).add(match);
        }
        List<AlbumGroup> groups = new ArrayList<>();
        for (AlbumGroup group : previous) {
            List<TrackMatch> tracks = grouped.remove(group.spotifyAlbumId());
            if (tracks != null) {
                groups.add(new AlbumGroup(group.spotifyAlbumId(), group.albumName(), group.artistName(), tracks,
                        group.candidates(), group.selectedCandidateId(), group.skipped(), group.lastSearch()));
            }
        }
        grouped.forEach((albumId, tracks) -> {
            SpotifyTrack first = tracks.getFirst().spotifyTrack();
            groups.add(new AlbumGroup(albumId, first.album(), firstArtist(first), tracks, new ArrayList<>(), null,
                    null, null));
        });
        return groups;
    }

    private static String firstArtist(SpotifyTrack track) {
        return track.artists().isEmpty() ? "" : track.artists().getFirst();
    }

    private static String key(SpotifyTrack track) {
        return Text.present(track.albumId())
                ? track.albumId()
                : "name:" + Json.write(List.of(firstArtist(track), track.album()));
    }
}
