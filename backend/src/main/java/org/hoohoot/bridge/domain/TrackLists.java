package org.hoohoot.bridge.domain;

import java.util.List;

public final class TrackLists {

    private static final int LENGTH_TOLERANCE_MS = 5000;

    private TrackLists() {
    }

    public static SongState songState(SpotifyTrack song, ReleaseTrack track) {
        String isrc = Matching.normalizeIsrc(song.isrc());
        if (!isrc.isEmpty() && track.isrcs().stream().anyMatch(value -> Matching.normalizeIsrc(value).equals(isrc))) {
            return SongState.FOUND;
        }
        String title = Matching.normalize(song.name());
        if (title.isEmpty() || !title.equals(Matching.normalize(track.title()))) {
            return SongState.NOT_FOUND;
        }
        boolean artist = Matching.artistOverlap(song.artists(), track.artist());
        boolean length = track.lengthMs() != null && Math.abs(track.lengthMs() - song.durationMs()) <= LENGTH_TOLERANCE_MS;
        if (artist && length && Matching.versionKey(song.name()).equals(Matching.versionKey(track.title()))) {
            return SongState.FOUND;
        }
        return artist || length ? SongState.PROBABLE : SongState.NOT_FOUND;
    }

    public static TrackList build(AlbumGroup group, String musicbrainzId, List<Edition> editions, String editionId,
            List<ReleaseTrack> tracks) {
        List<SpotifyTrack> songs = group.tracks().stream().map(TrackMatch::spotifyTrack).toList();
        return new TrackList(
                musicbrainzId,
                editionId,
                editions,
                tracks.stream()
                        .map(track -> new TrackList.Track(track.disc(), track.number(), track.title(), track.artist(),
                                track.lengthMs(), matches(songs, track)))
                        .toList(),
                songs.stream()
                        .map(song -> new TrackList.Song(song.id(), song.name(),
                                best(tracks.stream().map(track -> songState(song, track)).toList())))
                        .toList());
    }

    private static List<TrackList.SongMatch> matches(List<SpotifyTrack> songs, ReleaseTrack track) {
        return songs.stream()
                .map(song -> new TrackList.SongMatch(song.id(), songState(song, track)))
                .filter(match -> match.state() != SongState.NOT_FOUND)
                .toList();
    }

    private static SongState best(List<SongState> states) {
        if (states.contains(SongState.FOUND)) {
            return SongState.FOUND;
        }
        return states.contains(SongState.PROBABLE) ? SongState.PROBABLE : SongState.NOT_FOUND;
    }
}
