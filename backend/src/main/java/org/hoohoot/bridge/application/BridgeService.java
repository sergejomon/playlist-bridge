package org.hoohoot.bridge.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.Lock;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.AlbumCandidates;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.AlbumGroups;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.Approvals;
import org.hoohoot.bridge.domain.BridgeOverview;
import org.hoohoot.bridge.domain.ConfirmSummaries;
import org.hoohoot.bridge.domain.ConfirmSummary;
import org.hoohoot.bridge.domain.Decisions;
import org.hoohoot.bridge.domain.Edition;
import org.hoohoot.bridge.domain.LidarrCheck;
import org.hoohoot.bridge.domain.LidarrCheckState;
import org.hoohoot.bridge.domain.LidarrChecks;
import org.hoohoot.bridge.domain.LidarrClient;
import org.hoohoot.bridge.domain.LidarrOptions;
import org.hoohoot.bridge.domain.LidarrPage;
import org.hoohoot.bridge.domain.LidarrRootFolder;
import org.hoohoot.bridge.domain.Matching;
import org.hoohoot.bridge.domain.MusicBrainzClient;
import org.hoohoot.bridge.domain.MusicBrainzReference;
import org.hoohoot.bridge.domain.NavidromeClient;
import org.hoohoot.bridge.domain.PlannedAlbum;
import org.hoohoot.bridge.domain.PlanAction;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistLinks;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.ProgressStore;
import org.hoohoot.bridge.domain.ReleaseTrack;
import org.hoohoot.bridge.domain.SearchMode;
import org.hoohoot.bridge.domain.SearchRequest;
import org.hoohoot.bridge.domain.SongState;
import org.hoohoot.bridge.domain.SpotifyClient;
import org.hoohoot.bridge.domain.SpotifyPlaylist;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.hoohoot.bridge.domain.SyncApproval;
import org.hoohoot.bridge.domain.SyncApprovals;
import org.hoohoot.bridge.domain.SyncPreview;
import org.hoohoot.bridge.domain.SyncResult;
import org.hoohoot.bridge.domain.TrackList;
import org.hoohoot.bridge.domain.TrackLists;
import org.hoohoot.bridge.domain.TrackMatch;

public class BridgeService {

    private static final String BUSY = "Albums are being requested. Try again when that has finished.";
    private static final String SYNC_BUSY = "A playlist is being synced. Try again when that has finished.";
    private static final String UNKNOWN_PLAYLIST = "Another playlist was opened in this app. Reload the page.";
    private static final String BAD_REFERENCE =
            "That is not a MusicBrainz release ID or link. Paste one from musicbrainz.org.";
    private static final String RENAMED = "Your user name changed. Reload the page.";
    private static final Set<AlbumRequestStatus> RETRYABLE = Set.of(
            AlbumRequestStatus.NOT_FOUND, AlbumRequestStatus.FAILED, AlbumRequestStatus.SEARCH_UNKNOWN);
    private static final Set<AlbumRequestStatus> ATTENTION = Set.of(
            AlbumRequestStatus.NEEDS_ATTENTION, AlbumRequestStatus.NOT_FOUND, AlbumRequestStatus.FAILED,
            AlbumRequestStatus.SEARCH_UNKNOWN, AlbumRequestStatus.NEEDS_APPROVAL);
    private static final Set<LidarrCheckState> AWAITED = Set.of(
            LidarrCheckState.DOWNLOADED, LidarrCheckState.DOWNLOADING, LidarrCheckState.PARTIAL);

    private final SpotifyClient spotify;
    private final NavidromeClient navidrome;
    private final LidarrClient lidarr;
    private final MusicBrainzClient musicbrainz;
    private final ProgressStore store;
    private final Lock lidarrWrites;
    private final RunClock clock;
    private final Executor runner;
    private final UnaryOperator<LidarrOptions> offered;
    private final ArtistAdds artistAdds;
    private final List<Playlist> playlists = new ArrayList<>();
    private final List<PlaylistLink> links;
    private Playlist active;
    private Playlist locked;
    private boolean syncing;
    private boolean retired;
    private CompletableFuture<Void> run = CompletableFuture.completedFuture(null);

    public BridgeService(SpotifyClient spotify, NavidromeClient navidrome, LidarrClient lidarr,
            MusicBrainzClient musicbrainz, ProgressStore store, Lock lidarrWrites, RunClock clock, Executor runner) {
        this(spotify, navidrome, lidarr, musicbrainz, store, lidarrWrites, clock, runner, UnaryOperator.identity());
    }

    public BridgeService(SpotifyClient spotify, NavidromeClient navidrome, LidarrClient lidarr,
            MusicBrainzClient musicbrainz, ProgressStore store, Lock lidarrWrites, RunClock clock, Executor runner,
            UnaryOperator<LidarrOptions> offered) {
        this(spotify, navidrome, lidarr, musicbrainz, store, lidarrWrites, clock, runner, offered, new ArtistAdds());
    }

    public BridgeService(SpotifyClient spotify, NavidromeClient navidrome, LidarrClient lidarr,
            MusicBrainzClient musicbrainz, ProgressStore store, Lock lidarrWrites, RunClock clock, Executor runner,
            UnaryOperator<LidarrOptions> offered, ArtistAdds artistAdds) {
        this.offered = offered;
        this.artistAdds = artistAdds;
        this.spotify = spotify;
        this.navidrome = navidrome;
        this.lidarr = lidarr;
        this.musicbrainz = musicbrainz;
        this.store = store;
        this.lidarrWrites = lidarrWrites;
        this.clock = clock;
        this.runner = runner;
        ProgressStore.Stored stored = store.load();
        this.links = new ArrayList<>(stored.links());
        stored.sessions().forEach(session -> playlists.add(restore(session)));
        this.active = stored.activePlaylistId() == null
                ? null
                : find(stored.activePlaylistId()).orElse(playlists.isEmpty() ? null : playlists.getLast());
    }

    synchronized boolean retire() {
        if (locked != null) {
            return false;
        }
        retired = true;
        return true;
    }

    private void assertCurrent() {
        if (retired) {
            throw new BridgeException(RENAMED, 409);
        }
    }

    private Playlist restore(PlaylistSession session) {
        Playlist playlist = new Playlist(PlaylistLinks.moveLegacyLink(links, session, navidrome.target()));
        playlist.matches.replaceAll(BridgeService::doubtWhenLow);
        playlist.albumRequests.replaceAll(AlbumRequests::recoverInterrupted);
        return playlist;
    }

    private static TrackMatch doubtWhenLow(TrackMatch match) {
        if (match.confidence() != TrackMatch.Confidence.LOW || match.doubtful() != null) {
            return match;
        }
        return new TrackMatch(match.position(), match.spotifyTrack(), match.navidromeMatch(), match.confidence(),
                match.matchMethod(), match.closest(), true, match.userAccepted());
    }

    public static BridgeException unknownPlaylist() {
        return new BridgeException(UNKNOWN_PLAYLIST, 409);
    }

    public synchronized boolean has(String playlistId) {
        return find(playlistId).isPresent();
    }

    public Optional<PlaylistSession> getSession() {
        return getSession(PlaylistAddress.ACTIVE);
    }

    public synchronized Optional<PlaylistSession> getSession(PlaylistAddress at) {
        return Optional.ofNullable(target(at)).map(Playlist::snapshot);
    }

    public synchronized List<PlaylistLink> getLinks() {
        return List.copyOf(links);
    }

    synchronized Optional<PlaylistLink> link(String spotifyPlaylistId) {
        return PlaylistLinks.find(links, navidrome.target(), spotifyPlaylistId);
    }

    synchronized void putLink(PlaylistLink changed) {
        link(changed.spotifyPlaylistId()).ifPresentOrElse(
                known -> links.set(links.indexOf(known), changed),
                () -> links.add(changed));
    }

    synchronized void removeLink(PlaylistLink removed) {
        links.remove(removed);
    }

    public Optional<String> getPlaylistId() {
        return getPlaylistId(PlaylistAddress.ACTIVE);
    }

    public synchronized Optional<String> getPlaylistId(PlaylistAddress at) {
        return Optional.ofNullable(target(at))
                .flatMap(playlist -> PlaylistLinks.find(links, navidrome.target(), playlist.id))
                .map(PlaylistLink::playlistId);
    }

    public synchronized void openSession(String playlistId) {
        assertCurrent();
        active = require(playlistId);
        store.saveActivePlaylist(active.id);
    }

    public synchronized void removeSession(String playlistId) {
        assertCurrent();
        Playlist playlist = require(playlistId);
        assertUnlocked(playlist);
        playlists.remove(playlist);
        if (active == playlist) {
            active = playlists.isEmpty() ? null : playlists.getLast();
        }
        store.removeSession(playlist.id);
        store.saveActivePlaylist(active == null ? null : active.id);
    }

    public synchronized List<BridgeOverview> overview() {
        return playlists.stream().map(this::overview).toList();
    }

    private BridgeOverview overview(Playlist playlist) {
        return new BridgeOverview(
                playlist.id,
                playlist.name,
                playlist == active,
                playlist == locked,
                playlist.tracks.size(),
                (int) playlist.matches.stream().filter(Matching::matchCounts).count(),
                (int) playlist.albumGroups.stream()
                        .filter(group -> !Boolean.TRUE.equals(group.skipped()) && group.selectedCandidateId() == null)
                        .count(),
                playlist.albumRequests.size(),
                count(playlist, Set.of(AlbumRequestStatus.COMPLETED)),
                count(playlist, ATTENTION),
                PlaylistLinks.find(links, navidrome.target(), playlist.id)
                        .map(PlaylistLink::syncedSongIds)
                        .isPresent());
    }

    private static int count(Playlist playlist, Set<AlbumRequestStatus> statuses) {
        return (int) playlist.albumRequests.stream().filter(request -> statuses.contains(request.status())).count();
    }

    public void pollAllStatuses() {
        List<Playlist> all;
        synchronized (this) {
            all = List.copyOf(playlists);
        }
        for (Playlist playlist : all) {
            poll(playlist);
        }
    }

    public boolean isActiveBusy() {
        return isBusy(PlaylistAddress.ACTIVE);
    }

    public synchronized boolean isBusy(PlaylistAddress at) {
        return locked != null && locked == target(at);
    }

    public synchronized Optional<String> busyPlaylist() {
        return Optional.ofNullable(locked).map(playlist -> playlist.name);
    }

    public synchronized boolean isRunning() {
        return locked != null;
    }

    public synchronized boolean isSyncing() {
        return syncing;
    }

    public Optional<String> getRunError() {
        return getRunError(PlaylistAddress.ACTIVE);
    }

    public synchronized Optional<String> getRunError(PlaylistAddress at) {
        return Optional.ofNullable(target(at)).map(playlist -> playlist.runError);
    }

    public void waitForRun() {
        CompletableFuture<Void> current;
        synchronized (this) {
            current = run;
        }
        current.join();
    }

    public List<SpotifyPlaylist> listPlaylists() {
        return spotify.listPlaylists();
    }

    public PlaylistSession importAndMatch(String spotifyPlaylistId, String playlistName) {
        return importAndMatch(spotifyPlaylistId, playlistName, true);
    }

    public PlaylistSession importAndMatch(String spotifyPlaylistId, String playlistName, boolean activate) {
        Playlist existing;
        Runnable unchanged;
        synchronized (this) {
            existing = find(spotifyPlaylistId).orElse(null);
            unchanged = existing == null ? () -> {
            } : guard(existing);
        }
        SpotifyPlaylistTracks imported = spotify.getPlaylistTracks(spotifyPlaylistId);
        List<TrackMatch> matches = Matching.matchTracks(imported.tracks(), navidrome);
        synchronized (this) {
            unchanged.run();
            if (find(spotifyPlaylistId).orElse(null) != existing) {
                throw new BridgeException("This playlist changed during the import. Import it again.", 409);
            }
            PlaylistSession previous = existing == null ? null : existing.snapshot();
            List<TrackMatch> decided = previous == null ? matches : Decisions.keep(matches, previous.matches());
            Playlist playlist = new Playlist(new PlaylistSession(
                    spotifyPlaylistId,
                    playlistName,
                    imported.tracks(),
                    imported.skippedCount(),
                    decided,
                    AlbumGroups.build(decided, previous == null ? List.of() : previous.albumGroups()),
                    previous == null ? List.of() : previous.albumRequests(),
                    null,
                    previous == null ? null : previous.lidarrRootFolderId(),
                    previous == null ? null : previous.lidarrQualityProfileId(),
                    previous == null ? null : previous.lidarrMetadataProfileId(),
                    previous == null ? null : previous.confirmedAt(),
                    previous == null ? null : previous.awaitingGroupIds()));
            if (existing == null) {
                playlists.add(playlist);
            } else {
                playlists.set(playlists.indexOf(existing), playlist);
            }
            if (activate || (existing != null && active == existing)) {
                active = playlist;
            }
            persist(playlist);
            if (activate) {
                store.saveActivePlaylist(playlist.id);
            }
            return playlist.snapshot();
        }
    }

    public AlbumGroup searchAlbumCandidates(String groupId) {
        return searchAlbumCandidates(groupId, new SearchRequest(SearchMode.AUTO, null, null, null, null, null));
    }

    public AlbumGroup searchAlbumCandidates(String groupId, SearchRequest search) {
        return searchAlbumCandidates(PlaylistAddress.ACTIVE, groupId, search);
    }

    public AlbumGroup searchAlbumCandidates(PlaylistAddress at, String groupId, SearchRequest search) {
        Runnable unchanged;
        Playlist playlist;
        AlbumGroup group;
        synchronized (this) {
            unchanged = idleGuard(at);
            playlist = required(at);
            group = findGroup(playlist, groupId);
        }
        Map<String, AlbumCandidate> found = new LinkedHashMap<>();
        String artist = Objects.requireNonNullElse(search.artist(), group.artistName());
        switch (search.mode()) {
            case SONG -> searchSongs(group, search, found);
            case ALBUM -> searchAlbum(artist, group, search, found);
            case ARTIST -> AlbumCandidates.merge(found, musicbrainz.getArtistReleaseGroups(artist));
            case MBID -> AlbumCandidates.merge(found, findReleaseGroup(search.mbid()).stream().toList());
            case AUTO -> {
                searchSongs(group, search, found);
                if (found.isEmpty()) {
                    searchAlbum(artist, group, search, found);
                }
            }
        }
        synchronized (this) {
            unchanged.run();
            AlbumGroup searched = AlbumCandidates.applySearch(stillCurrent(playlist, groupId), search.mode(), found);
            playlist.put(searched);
            persist(playlist);
            return searched;
        }
    }

    private void searchAlbum(String artist, AlbumGroup group, SearchRequest search,
            Map<String, AlbumCandidate> found) {
        AlbumCandidates.merge(found, musicbrainz.searchReleaseGroups(
                artist, Objects.requireNonNullElse(search.album(), group.albumName())));
    }

    private Optional<AlbumCandidate> findReleaseGroup(String text) {
        MusicBrainzReference reference = MusicBrainzReference.parse(text)
                .orElseThrow(() -> new BridgeException(BAD_REFERENCE, 400));
        return switch (reference.kind()) {
            case RELEASE_GROUP -> musicbrainz.getReleaseGroup(reference.id());
            case RELEASE -> musicbrainz.getReleaseGroupOfRelease(reference.id());
            case EITHER -> musicbrainz.getReleaseGroup(reference.id())
                    .or(() -> musicbrainz.getReleaseGroupOfRelease(reference.id()));
        };
    }

    public LidarrPage lidarrPage(PlaylistAddress at, String groupId, String musicbrainzId, String lidarrPublicUrl) {
        AlbumGroup group;
        synchronized (this) {
            group = findGroup(required(at), groupId);
        }
        if (musicbrainzId != null
                && group.candidates().stream().noneMatch(c -> c.musicbrainzId().equals(musicbrainzId))) {
            throw new BridgeException("The release is not in the candidate list", 400);
        }
        String chosen = musicbrainzId != null ? musicbrainzId : group.selectedCandidateId();
        if (chosen == null) {
            throw new BridgeException("Choose a release first, then open it in Lidarr.", 400);
        }
        boolean known = lidarr.lookupAlbum(chosen).filter(album -> album.id() > 0).isPresent();
        return LidarrPage.of(lidarrPublicUrl, known, chosen);
    }

    private void searchSongs(AlbumGroup group, SearchRequest search, Map<String, AlbumCandidate> found) {
        List<SpotifyTrack> tracks = group.tracks().stream()
                .map(TrackMatch::spotifyTrack)
                .filter(track -> search.trackId() == null || track.id().equals(search.trackId()))
                .toList();
        if (tracks.isEmpty()) {
            throw new BridgeException("The song is not in this album group", 400);
        }
        boolean edited = search.title() != null || search.artist() != null;
        for (SpotifyTrack track : tracks) {
            List<AlbumCandidate> byIsrc = track.isrc() != null && !track.isrc().isEmpty() && !edited
                    ? musicbrainz.searchByIsrc(track.isrc())
                    : List.of();
            AlbumCandidates.merge(found, byIsrc, track.id(), false);
            if (!byIsrc.isEmpty() && search.mode() == SearchMode.AUTO) {
                continue;
            }
            String artist = Objects.requireNonNullElseGet(search.artist(), () -> firstArtist(track, group));
            String title = Objects.requireNonNullElse(search.title(), track.name());
            AlbumCandidates.merge(found, musicbrainz.searchRecordings(artist, title), track.id(), true);
        }
    }

    private static String firstArtist(SpotifyTrack track, AlbumGroup group) {
        return track.artists().stream()
                .findFirst()
                .filter(artist -> !artist.isEmpty())
                .orElse(group.artistName());
    }

    public TrackList loadTrackList(String groupId, String musicbrainzId, String editionId) {
        return loadTrackList(PlaylistAddress.ACTIVE, groupId, musicbrainzId, editionId);
    }

    public TrackList loadTrackList(PlaylistAddress at, String groupId, String musicbrainzId, String editionId) {
        Runnable unchanged;
        Playlist playlist;
        AlbumGroup group;
        synchronized (this) {
            unchanged = idleGuard(at);
            playlist = required(at);
            group = findGroup(playlist, groupId);
        }
        if (group.candidates().stream().noneMatch(c -> c.musicbrainzId().equals(musicbrainzId))) {
            throw new BridgeException("The release is not in the candidate list", 400);
        }
        List<Edition> editions = musicbrainz.getEditions(musicbrainzId);
        if (editionId != null && editions.stream().noneMatch(edition -> edition.id().equals(editionId))) {
            throw new BridgeException("Unknown version of this release", 400);
        }
        String chosen = editionId != null ? editionId : editions.stream().map(Edition::id).findFirst().orElse(null);
        List<ReleaseTrack> tracks = chosen == null ? List.of() : musicbrainz.getReleaseTracks(chosen);
        synchronized (this) {
            unchanged.run();
            AlbumGroup current = stillCurrent(playlist, groupId);
            TrackList list = TrackLists.build(current, musicbrainzId, editions, chosen, tracks);
            List<AlbumCandidate> proven = current.candidates().stream()
                    .map(candidate -> candidate.musicbrainzId().equals(musicbrainzId)
                            ? AlbumCandidates.addTrackIds(candidate, songs(list, SongState.FOUND),
                                    songs(list, SongState.PROBABLE))
                            : candidate)
                    .toList();
            playlist.put(new AlbumGroup(current.spotifyAlbumId(), current.albumName(), current.artistName(),
                    current.tracks(), proven, current.selectedCandidateId(), current.skipped(), current.lastSearch()));
            persist(playlist);
            return list;
        }
    }

    private static List<String> songs(TrackList list, SongState state) {
        return list.songs().stream().filter(song -> song.state() == state).map(TrackList.Song::trackId).toList();
    }

    public AlbumGroup selectCandidate(String groupId, String musicbrainzId) {
        return selectCandidate(PlaylistAddress.ACTIVE, groupId, musicbrainzId);
    }

    public synchronized AlbumGroup selectCandidate(PlaylistAddress at, String groupId, String musicbrainzId) {
        assertEditable(at);
        Playlist playlist = required(at);
        AlbumGroup group = findGroup(playlist, groupId);
        if (musicbrainzId != null
                && group.candidates().stream().noneMatch(c -> c.musicbrainzId().equals(musicbrainzId))) {
            throw new BridgeException("The selected release is not in the candidate list", 400);
        }
        AlbumGroup selected = new AlbumGroup(group.spotifyAlbumId(), group.albumName(), group.artistName(),
                group.tracks(), group.candidates(), musicbrainzId, group.skipped(), group.lastSearch());
        playlist.put(selected);
        persist(playlist);
        return selected;
    }

    public AlbumGroup skipAlbumGroup(String groupId, boolean skipped) {
        return skipAlbumGroup(PlaylistAddress.ACTIVE, groupId, skipped);
    }

    public synchronized AlbumGroup skipAlbumGroup(PlaylistAddress at, String groupId, boolean skipped) {
        assertEditable(at);
        Playlist playlist = required(at);
        AlbumGroup group = findGroup(playlist, groupId);
        AlbumGroup changed = new AlbumGroup(group.spotifyAlbumId(), group.albumName(), group.artistName(),
                group.tracks(), group.candidates(), group.selectedCandidateId(), skipped, group.lastSearch());
        playlist.put(changed);
        persist(playlist);
        return changed;
    }

    public void acceptDoubtfulMatch(int position, boolean accepted) {
        acceptDoubtfulMatch(PlaylistAddress.ACTIVE, position, accepted);
    }

    public synchronized void acceptDoubtfulMatch(PlaylistAddress at, int position, boolean accepted) {
        assertEditable(at);
        Playlist playlist = required(at);
        try {
            playlist.matches = Decisions.decide(playlist.matches, position, accepted);
        } catch (IllegalArgumentException e) {
            throw new BridgeException(e.getMessage(), 400);
        }
        regroup(playlist);
        persist(playlist);
    }

    public LidarrOptions getLidarrOptions() {
        return offered.apply(
                new LidarrOptions(lidarr.getRootFolders(), lidarr.getQualityProfiles(), lidarr.getMetadataProfiles()));
    }

    public void setLidarrOptions(int rootFolderId, int qualityProfileId, int metadataProfileId) {
        setLidarrOptions(PlaylistAddress.ACTIVE, rootFolderId, qualityProfileId, metadataProfileId);
    }

    public void setLidarrOptions(PlaylistAddress at, int rootFolderId, int qualityProfileId, int metadataProfileId) {
        Runnable unchanged;
        Playlist playlist;
        synchronized (this) {
            unchanged = idleGuard(at);
            playlist = required(at);
        }
        LidarrOptions options = getLidarrOptions();
        synchronized (this) {
            unchanged.run();
            if (target(at) != playlist) {
                throw new BridgeException("Another playlist was opened. Select the options again.", 409);
            }
            LidarrRootFolder rootFolder = options.rootFolders().stream()
                    .filter(folder -> folder.id() == rootFolderId)
                    .findFirst()
                    .orElseThrow(() -> new BridgeException("Unknown root folder", 400));
            if (!rootFolder.accessible()) {
                throw new BridgeException("The root folder is not accessible", 400);
            }
            if (options.qualityProfiles().stream().noneMatch(profile -> profile.id() == qualityProfileId)) {
                throw new BridgeException("Unknown quality profile", 400);
            }
            if (options.metadataProfiles().stream().noneMatch(profile -> profile.id() == metadataProfileId)) {
                throw new BridgeException("Unknown metadata profile", 400);
            }
            playlist.lidarrRootFolderId = rootFolderId;
            playlist.lidarrQualityProfileId = qualityProfileId;
            playlist.lidarrMetadataProfileId = metadataProfileId;
            persist(playlist);
        }
    }

    public ConfirmSummary buildConfirmSummary() {
        return buildConfirmSummary(PlaylistAddress.ACTIVE);
    }

    public ConfirmSummary buildConfirmSummary(PlaylistAddress at) {
        PlaylistSession session;
        synchronized (this) {
            session = required(at).snapshot();
        }
        return ConfirmSummaries.build(session, lidarr, offered);
    }

    public List<AlbumRequest> confirm(String planId, Approvals approvals) {
        return confirm(PlaylistAddress.ACTIVE, planId, approvals);
    }

    public List<AlbumRequest> confirm(PlaylistAddress at, String planId, Approvals approvals) {
        return startRun(at, playlist -> {
            ConfirmSummary summary = ConfirmSummaries.build(snapshot(playlist), lidarr, offered);
            if (!summary.planId().equals(planId)) {
                throw new PlanConflictException("The plan changed. Review the new summary and confirm again.", summary);
            }
            List<PlannedAlbum> open = summary.albums().stream().filter(album -> !album.alreadyRequested()).toList();
            List<PlannedAlbum> blocked = open.stream().filter(album -> album.action() == PlanAction.BLOCKED).toList();
            if (!blocked.isEmpty()) {
                String reasons = String.join("; ", blocked.stream()
                        .map(album -> album.albumName() + ": " + album.reason())
                        .toList());
                throw new PlanConflictException("Some albums are blocked. Resolve or skip them. " + reasons, summary);
            }
            List<AlbumRequest> created = open.stream()
                    .map(album -> AlbumRequests.create(album, summary, approvals))
                    .toList();
            List<String> ids = created.stream().map(AlbumRequest::musicbrainzId).toList();
            return () -> {
                playlist.albumRequests = new ArrayList<>(Stream.concat(
                        playlist.albumRequests.stream().filter(request -> !ids.contains(request.musicbrainzId())),
                        created.stream()).toList());
                playlist.confirmedAt = Timestamps.format(clock.now());
                return ids;
            };
        });
    }

    public List<AlbumRequest> resume() {
        return resume(PlaylistAddress.ACTIVE);
    }

    public List<AlbumRequest> resume(PlaylistAddress at) {
        return startRun(at, playlist -> () -> playlist.albumRequests.stream()
                .filter(AlbumRequests::isResumable)
                .map(AlbumRequest::musicbrainzId)
                .toList());
    }

    public List<AlbumRequest> retrySearch(String musicbrainzId) {
        return retrySearch(PlaylistAddress.ACTIVE, musicbrainzId);
    }

    public List<AlbumRequest> retrySearch(PlaylistAddress at, String musicbrainzId) {
        return startRun(at, playlist -> {
            AlbumRequest request = snapshot(playlist).albumRequests().stream()
                    .filter(r -> r.musicbrainzId().equals(musicbrainzId))
                    .findFirst()
                    .orElseThrow(() -> new BridgeException("This album was not requested", 400));
            if (request.step() != AlbumRequestStep.DONE || !RETRYABLE.contains(request.status())) {
                throw new BridgeException("A search cannot be repeated while the status is "
                        + request.status().name().toLowerCase(Locale.ROOT), 409);
            }
            return () -> {
                playlist.put(RequestDraft.change(playlist.request(musicbrainzId), draft -> {
                    draft.status = AlbumRequestStatus.PENDING;
                    draft.step = AlbumRequestStep.QUEUED;
                    draft.searchCommandId = null;
                    draft.searchCompletedAt = null;
                    draft.seenInQueue = null;
                    draft.message = null;
                    draft.readError = null;
                }));
                return List.of(musicbrainzId);
            };
        });
    }

    private List<AlbumRequest> startRun(PlaylistAddress at, Function<Playlist, Supplier<List<String>>> prepare) {
        Playlist playlist = lock(at, false);
        CompletableFuture<Void> done = new CompletableFuture<>();
        boolean started = false;
        try {
            Supplier<List<String>> apply = prepare.apply(playlist);
            List<String> ids;
            List<AlbumRequest> accepted;
            synchronized (this) {
                List<AlbumRequest> previousRequests = new ArrayList<>(playlist.albumRequests);
                String previousConfirmedAt = playlist.confirmedAt;
                ids = apply.get();
                try {
                    persist(playlist);
                } catch (RuntimeException e) {
                    playlist.albumRequests = previousRequests;
                    playlist.confirmedAt = previousConfirmedAt;
                    throw e;
                }
                playlist.runError = null;
                accepted = List.copyOf(playlist.albumRequests);
                run = done;
            }
            runner.execute(() -> runRequests(playlist, ids, done));
            started = true;
            return accepted;
        } finally {
            if (!started) {
                unlock();
                done.complete(null);
            }
        }
    }

    private void runRequests(Playlist playlist, List<String> ids, CompletableFuture<Void> done) {
        String error = "The request run stopped unexpectedly";
        try {
            error = new RequestRun(this, playlist, lidarr, lidarrWrites, artistAdds, clock, () -> persist(playlist))
                    .run(ids);
        } finally {
            synchronized (this) {
                playlist.runError = error;
                unlock();
            }
            done.complete(null);
        }
    }

    public List<AlbumRequest> pollAlbumStatus() {
        return pollAlbumStatus(PlaylistAddress.ACTIVE);
    }

    public List<AlbumRequest> pollAlbumStatus(PlaylistAddress at) {
        Playlist playlist;
        synchronized (this) {
            playlist = required(at);
        }
        return poll(playlist);
    }

    private List<AlbumRequest> poll(Playlist playlist) {
        new StatusPoll(this, playlist, lidarr, clock).run();
        synchronized (this) {
            persist(playlist);
            return List.copyOf(playlist.albumRequests);
        }
    }

    public List<LidarrCheck> checkLidarr() {
        return checkLidarr(PlaylistAddress.ACTIVE);
    }

    public List<LidarrCheck> checkLidarr(PlaylistAddress at) {
        Playlist playlist;
        PlaylistSession session;
        synchronized (this) {
            playlist = required(at);
            session = playlist.snapshot();
        }
        List<LidarrCheck> checks = LidarrChecks.check(session, lidarr);
        synchronized (this) {
            playlist.awaitingGroupIds = checks.stream()
                    .filter(check -> AWAITED.contains(check.state()))
                    .map(LidarrCheck::groupId)
                    .toList();
            persist(playlist);
        }
        return checks;
    }

    public boolean isAwaitingNavidrome() {
        return isAwaitingNavidrome(PlaylistAddress.ACTIVE);
    }

    public synchronized boolean isAwaitingNavidrome(PlaylistAddress at) {
        Playlist playlist = target(at);
        if (playlist == null) {
            return false;
        }
        List<String> completed = playlist.albumRequests.stream()
                .filter(request -> request.status() == AlbumRequestStatus.COMPLETED)
                .map(AlbumRequest::musicbrainzId)
                .toList();
        List<String> awaiting = Objects.requireNonNullElse(playlist.awaitingGroupIds, List.of());
        return playlist.albumGroups.stream().anyMatch(group -> awaiting.contains(group.spotifyAlbumId())
                || (group.selectedCandidateId() != null && completed.contains(group.selectedCandidateId())));
    }

    public int rematchMissing() {
        return rematchMissing(PlaylistAddress.ACTIVE);
    }

    public int rematchMissing(PlaylistAddress at) {
        Playlist playlist;
        Runnable unchanged;
        List<TrackMatch> missing;
        synchronized (this) {
            playlist = required(at);
            unchanged = guard(playlist);
            missing = playlist.matches.stream().filter(match -> !Matching.matchCounts(match)).toList();
        }
        List<TrackMatch> fresh = Matching.matchTracks(missing.stream().map(TrackMatch::spotifyTrack).toList(), navidrome);
        synchronized (this) {
            unchanged.run();
            Map<Integer, TrackMatch> renewed = new LinkedHashMap<>();
            Decisions.keep(fresh.stream().map(match -> at(match, missing.get(match.position()).position())).toList(),
                    playlist.matches)
                    .forEach(match -> renewed.put(match.position(), match));
            long before = playlist.matches.stream().filter(Matching::matchCounts).count();
            playlist.matches.replaceAll(match -> Matching.matchCounts(match)
                    ? match
                    : renewed.getOrDefault(match.position(), match));
            regroup(playlist);
            persist(playlist);
            return (int) (playlist.matches.stream().filter(Matching::matchCounts).count() - before);
        }
    }

    public SyncPreview previewSync() {
        return previewSync(PlaylistAddress.ACTIVE);
    }

    public SyncPreview previewSync(PlaylistAddress at) {
        Playlist playlist;
        Runnable unchanged;
        synchronized (this) {
            unchanged = idleGuard(at);
            playlist = required(at);
        }
        Runnable current = () -> {
            unchanged.run();
            if (target(at) != playlist) {
                throw new BridgeException("Another playlist was opened. Preview again.", 409);
            }
        };
        try {
            rematch(playlist, current);
            return syncOf(playlist).plan(current).preview();
        } finally {
            persist(playlist);
        }
    }

    public SyncResult sync(String previewId, SyncApprovals approvals) {
        return sync(PlaylistAddress.ACTIVE, previewId, approvals);
    }

    public SyncResult sync(PlaylistAddress at, String previewId, SyncApprovals approvals) {
        Playlist playlist = lock(at, true);
        try {
            Runnable unguarded = () -> {
            };
            rematch(playlist, unguarded);
            Sync sync = syncOf(playlist);
            Sync.Plan plan = sync.plan(unguarded);
            Optional<String> refusal = refusal(plan.preview(), previewId, approvals);
            if (refusal.isPresent()) {
                sync.saveOrFail("Nothing was written to Navidrome.");
                throw new SyncConflictException(refusal.get(), plan.preview());
            }
            return sync.write(plan);
        } finally {
            unlock();
        }
    }

    private Sync syncOf(Playlist playlist) {
        return new Sync(this, navidrome, snapshot(playlist), () -> persist(playlist));
    }

    private void rematch(Playlist playlist, Runnable guard) {
        List<TrackMatch> fresh = Matching.matchTracks(playlist.tracks, navidrome);
        synchronized (this) {
            guard.run();
            playlist.matches = Decisions.keep(fresh, playlist.matches);
            regroup(playlist);
        }
    }

    private static Optional<String> refusal(SyncPreview preview, String previewId, SyncApprovals approvals) {
        if (!preview.previewId().equals(previewId)) {
            return Optional.of("The preview changed. Review the new preview and sync again.");
        }
        if (preview.blocked() != null) {
            return Optional.of(preview.blocked());
        }
        List<String> missing = preview.requiredApprovals().stream()
                .filter(required -> !Boolean.TRUE.equals(given(approvals, required)))
                .map(BridgeService::wireName)
                .toList();
        return missing.isEmpty()
                ? Optional.empty()
                : Optional.of("Approval is required: " + String.join(", ", missing));
    }

    private static Boolean given(SyncApprovals approvals, SyncApproval approval) {
        return switch (approval) {
            case RECREATE -> approvals.recreate();
            case SHRINK -> approvals.shrink();
            case REMOVE_MANUAL -> approvals.removeManual();
            case CREATE_ANYWAY -> approvals.createAnyway();
        };
    }

    private static String wireName(SyncApproval approval) {
        return switch (approval) {
            case RECREATE -> "recreate";
            case SHRINK -> "shrink";
            case REMOVE_MANUAL -> "removeManual";
            case CREATE_ANYWAY -> "createAnyway";
        };
    }

    private static TrackMatch at(TrackMatch match, int position) {
        return new TrackMatch(position, match.spotifyTrack(), match.navidromeMatch(), match.confidence(),
                match.matchMethod(), match.closest(), match.doubtful(), match.userAccepted());
    }

    private static void regroup(Playlist playlist) {
        playlist.albumGroups = new ArrayList<>(AlbumGroups.build(playlist.matches, playlist.albumGroups));
    }

    private synchronized PlaylistSession snapshot(Playlist playlist) {
        return playlist.snapshot();
    }

    private synchronized void persist(Playlist playlist) {
        assertCurrent();
        if (playlists.contains(playlist)) {
            store.save(playlist.snapshot(), List.copyOf(links));
        }
    }

    private Optional<Playlist> find(String playlistId) {
        return playlists.stream().filter(playlist -> playlist.id.equals(playlistId)).findFirst();
    }

    private Playlist require(String playlistId) {
        return find(playlistId).orElseThrow(() -> new BridgeException("This playlist is not imported", 400));
    }

    private Playlist target(PlaylistAddress at) {
        return at.playlistId() == null
                ? active
                : find(at.playlistId()).orElseThrow(BridgeService::unknownPlaylist);
    }

    private Playlist required(PlaylistAddress at) {
        Playlist playlist = target(at);
        if (playlist == null) {
            throw new BridgeException("No active session", 400);
        }
        return playlist;
    }

    private static AlbumGroup findGroup(Playlist playlist, String groupId) {
        return playlist.albumGroups.stream()
                .filter(group -> group.spotifyAlbumId().equals(groupId))
                .findFirst()
                .orElseThrow(() -> new BridgeException("Unknown album group", 400));
    }

    private AlbumGroup stillCurrent(Playlist playlist, String groupId) {
        return playlist.albumGroups.stream()
                .filter(group -> playlists.contains(playlist) && group.spotifyAlbumId().equals(groupId))
                .findFirst()
                .orElseThrow(() -> new BridgeException("The album group changed during the search. Search again.", 409));
    }

    private void assertIdle(Playlist wanted) {
        if (locked != null) {
            String name = locked != wanted ? " (" + locked.name + ")" : "";
            throw new BridgeException(busyMessage() + name, 409);
        }
    }

    private void assertUnlocked(Playlist playlist) {
        if (locked == playlist) {
            throw new BridgeException(busyMessage(), 409);
        }
    }

    private void assertEditable(PlaylistAddress at) {
        Playlist playlist = target(at);
        if (playlist != null) {
            assertUnlocked(playlist);
        }
    }

    private String busyMessage() {
        return syncing ? SYNC_BUSY : BUSY;
    }

    private synchronized Playlist lock(PlaylistAddress at, boolean forSync) {
        assertCurrent();
        assertIdle(target(at));
        Playlist playlist = required(at);
        locked = playlist;
        syncing = forSync;
        playlist.revision++;
        return playlist;
    }

    private synchronized void unlock() {
        locked = null;
        syncing = false;
    }

    private Runnable idleGuard(PlaylistAddress at) {
        Playlist playlist = target(at);
        return playlist == null ? () -> {
        } : guard(playlist);
    }

    private Runnable guard(Playlist playlist) {
        assertUnlocked(playlist);
        int revision = playlist.revision;
        return () -> {
            if (locked == playlist || playlist.revision != revision) {
                throw new BridgeException(busyMessage(), 409);
            }
            if (!playlists.contains(playlist)) {
                throw new BridgeException("This playlist was imported again or removed. Try again.", 409);
            }
        };
    }
}
