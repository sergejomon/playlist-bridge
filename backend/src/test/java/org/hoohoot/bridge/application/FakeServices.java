package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.domain.Fixtures.song;
import static org.hoohoot.bridge.domain.Fixtures.track;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.Edition;
import org.hoohoot.bridge.domain.MusicBrainzClient;
import org.hoohoot.bridge.domain.NavidromeClient;
import org.hoohoot.bridge.domain.NavidromeException;
import org.hoohoot.bridge.domain.NavidromePlaylist;
import org.hoohoot.bridge.domain.NavidromePlaylistContent;
import org.hoohoot.bridge.domain.NavidromeSong;
import org.hoohoot.bridge.domain.NavidromeTarget;
import org.hoohoot.bridge.domain.ReleaseTrack;
import org.hoohoot.bridge.domain.SpotifyClient;
import org.hoohoot.bridge.domain.SpotifyPlaylist;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;

final class FakeServices {

    private FakeServices() {
    }

    static final List<SpotifyTrack> ROAD_TRACKS = List.of(
            track().id("dt-1").name("Bohemian Rhapsody").artists("Queen").album("A Night at the Opera").albumId("sa-1").build(),
            track().id("dt-2").name("Stairway to Heaven").artists("Led Zeppelin").album("Led Zeppelin IV").albumId("sa-2").build(),
            track().id("dt-3").name("Hotel California").artists("Eagles").album("Hotel California").albumId("sa-3").build(),
            track().id("dt-4").name("Comfortably Numb").artists("Pink Floyd").album("The Wall").albumId("sa-4").build());

    static final class Spotify implements SpotifyClient {
        Function<String, SpotifyPlaylistTracks> tracks = id -> new SpotifyPlaylistTracks(ROAD_TRACKS, 0);

        @Override
        public String getAuthUrl(String state) {
            return "fake://spotify";
        }

        @Override
        public void connect(String accessToken, Duration lifetime) {
        }

        @Override
        public boolean isConnected() {
            return true;
        }

        @Override
        public List<SpotifyPlaylist> listPlaylists() {
            return List.of(new SpotifyPlaylist("demo-pl-1", "Road Trip Vibes", 4, null));
        }

        @Override
        public SpotifyPlaylistTracks getPlaylistTracks(String playlistId) {
            return tracks.apply(playlistId);
        }
    }

    enum WriteFailure {
        NOT_APPLIED,
        LOST,
        UNKNOWN
    }

    record Write(String method, String target, List<String> songIds) {
    }

    record StoredPlaylist(String id, String name, String owner, boolean readonly, List<String> songIds) {
    }

    static final class Navidrome implements NavidromeClient {
        final List<StoredPlaylist> playlists = new ArrayList<>();
        final List<Write> writes = new ArrayList<>();
        final Set<String> dropped = new HashSet<>();
        WriteFailure writeFailure;
        boolean readFailure;
        Runnable beforeWrite = () -> {
        };
        private int nextId = 1;
        final List<NavidromeSong> songs = new ArrayList<>(List.of(
                song().id("ns-1").title("Bohemian Rhapsody").artist("Queen").album("A Night at the Opera").build(),
                song().id("ns-3").title("Hotel California").artist("Eagles").album("Hotel California").build()));
        Function<String, List<NavidromeSong>> search = query -> List.copyOf(songs);
        volatile String user = "listener";

        @Override
        public NavidromeTarget target() {
            return new NavidromeTarget("fake://navidrome", user);
        }

        @Override
        public List<NavidromeSong> search(String query, int songCount) {
            return search.apply(query);
        }

        @Override
        public List<NavidromeSong> getAlbumSongs(String albumId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<NavidromePlaylist> getPlaylists() {
            checkRead();
            return playlists.stream()
                    .map(p -> new NavidromePlaylist(p.id(), p.name(), p.owner(), p.readonly()))
                    .toList();
        }

        @Override
        public NavidromePlaylistContent getPlaylist(String id) {
            checkRead();
            return content(find(id));
        }

        @Override
        public NavidromePlaylistContent createPlaylist(String name, List<String> songIds) {
            return write("create", name, songIds, () -> add(name, List.of()).id());
        }

        @Override
        public NavidromePlaylistContent replacePlaylistSongs(String id, List<String> songIds) {
            return write("replace", id, songIds, () -> find(id).id());
        }

        StoredPlaylist add(String name, List<String> songIds) {
            return add(name, songIds, target().username());
        }

        StoredPlaylist add(String name, List<String> songIds, String owner) {
            StoredPlaylist playlist = new StoredPlaylist("pl-" + nextId++, name, owner, false, List.copyOf(songIds));
            playlists.add(playlist);
            return playlist;
        }

        void change(String id, String owner, boolean readonly, List<String> songIds) {
            StoredPlaylist known = find(id);
            playlists.set(playlists.indexOf(known),
                    new StoredPlaylist(id, known.name(), owner, readonly, List.copyOf(songIds)));
        }

        void setSongs(String id, String... songIds) {
            StoredPlaylist known = find(id);
            change(id, known.owner(), known.readonly(), List.of(songIds));
        }

        private NavidromePlaylistContent write(String method, String target, List<String> songIds,
                Supplier<String> pick) {
            writes.add(new Write(method, target, List.copyOf(songIds)));
            beforeWrite.run();
            if (writeFailure == WriteFailure.NOT_APPLIED || writeFailure == WriteFailure.UNKNOWN) {
                throw failure(writeFailure);
            }
            String id = pick.get();
            setSongs(id, songIds.stream().filter(songId -> !dropped.contains(songId)).toArray(String[]::new));
            if (writeFailure == WriteFailure.LOST) {
                throw failure(writeFailure);
            }
            return content(find(id));
        }

        private static NavidromeException failure(WriteFailure kind) {
            return new NavidromeException("fake " + kind.name().toLowerCase(Locale.ROOT),
                    kind == WriteFailure.NOT_APPLIED
                            ? NavidromeException.Kind.NOT_APPLIED
                            : NavidromeException.Kind.UNKNOWN);
        }

        private void checkRead() {
            if (readFailure) {
                throw failure(WriteFailure.UNKNOWN);
            }
        }

        private StoredPlaylist find(String id) {
            return playlists.stream()
                    .filter(p -> p.id().equals(id))
                    .findFirst()
                    .orElseThrow(() -> new NavidromeException("fake not found", NavidromeException.Kind.NOT_APPLIED,
                            true));
        }

        private NavidromePlaylistContent content(StoredPlaylist playlist) {
            return new NavidromePlaylistContent(playlist.id(), playlist.name(), playlist.owner(), playlist.readonly(),
                    playlist.songIds().stream()
                            .map(id -> songs.stream()
                                    .filter(s -> s.id().equals(id))
                                    .findFirst()
                                    .orElseGet(() -> song().id(id).title(id).build()))
                            .toList());
        }

        @Override
        public boolean testConnection() {
            return true;
        }
    }

    static final class MusicBrainz implements MusicBrainzClient {
        final List<String> isrcSearches = new ArrayList<>();
        final List<String> recordingSearches = new ArrayList<>();
        final List<String> releaseGroupSearches = new ArrayList<>();
        Function<String, List<AlbumCandidate>> byIsrc = isrc -> List.of();
        BiFunction<String, String, List<AlbumCandidate>> recordings = (artist, title) -> List.of();
        BiFunction<String, String, List<AlbumCandidate>> releaseGroups = (artist, album) -> List.of();
        final List<String> artistSearches = new ArrayList<>();
        final List<String> groupLookups = new ArrayList<>();
        final List<String> releaseLookups = new ArrayList<>();
        Function<String, List<AlbumCandidate>> artistGroups = artist -> List.of();
        Function<String, Optional<AlbumCandidate>> groups = id -> Optional.empty();
        Function<String, Optional<AlbumCandidate>> groupsOfReleases = id -> Optional.empty();
        List<Edition> editions = List.of();
        List<ReleaseTrack> releaseTracks = List.of();

        @Override
        public List<AlbumCandidate> searchByIsrc(String isrc) {
            isrcSearches.add(isrc);
            return byIsrc.apply(isrc);
        }

        @Override
        public List<AlbumCandidate> searchRecordings(String artist, String title) {
            recordingSearches.add(artist + "|" + title);
            return recordings.apply(artist, title);
        }

        @Override
        public List<AlbumCandidate> searchReleaseGroups(String artist, String album) {
            releaseGroupSearches.add(artist + "|" + album);
            return releaseGroups.apply(artist, album);
        }

        @Override
        public List<AlbumCandidate> getArtistReleaseGroups(String artist) {
            artistSearches.add(artist);
            return artistGroups.apply(artist);
        }

        @Override
        public Optional<AlbumCandidate> getReleaseGroup(String releaseGroupId) {
            groupLookups.add(releaseGroupId);
            return groups.apply(releaseGroupId);
        }

        @Override
        public Optional<AlbumCandidate> getReleaseGroupOfRelease(String releaseId) {
            releaseLookups.add(releaseId);
            return groupsOfReleases.apply(releaseId);
        }

        @Override
        public List<Edition> getEditions(String releaseGroupId) {
            return editions;
        }

        @Override
        public List<ReleaseTrack> getReleaseTracks(String editionId) {
            return releaseTracks;
        }
    }
}
