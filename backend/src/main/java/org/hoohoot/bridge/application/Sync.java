package org.hoohoot.bridge.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.hoohoot.bridge.domain.LidarrState;
import org.hoohoot.bridge.domain.Matching;
import org.hoohoot.bridge.domain.NavidromeClient;
import org.hoohoot.bridge.domain.NavidromeException;
import org.hoohoot.bridge.domain.NavidromePlaylist;
import org.hoohoot.bridge.domain.NavidromePlaylistContent;
import org.hoohoot.bridge.domain.NavidromeSong;
import org.hoohoot.bridge.domain.NavidromeTarget;
import org.hoohoot.bridge.domain.PendingWrite;
import org.hoohoot.bridge.domain.PlaylistLink;
import org.hoohoot.bridge.domain.PlaylistLinks;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.PreviewSong;
import org.hoohoot.bridge.domain.SpotifyTrack;
import org.hoohoot.bridge.domain.SyncApproval;
import org.hoohoot.bridge.domain.SyncMode;
import org.hoohoot.bridge.domain.SyncPreview;
import org.hoohoot.bridge.domain.SyncResult;
import org.hoohoot.bridge.domain.TrackMatch;

final class Sync {

    private static final String SUFFIX = "Playlist Bridge";
    private static final String NOTHING_WRITTEN = "Nothing was written to Navidrome.";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    record Plan(
            SyncPreview preview,
            List<NavidromeSong> songs,
            PlaylistLink link,
            List<String> currentIds,
            List<String> knownPlaylistIds) {
    }

    private record Difference(
            List<PreviewSong> toAdd,
            List<PreviewSong> toRemove,
            List<PreviewSong> toKeep,
            List<PreviewSong> manualRemovals,
            boolean orderChanged) {
    }

    private final BridgeService bridge;
    private final NavidromeClient navidrome;
    private final PlaylistSession session;
    private final Runnable save;

    Sync(BridgeService bridge, NavidromeClient navidrome, PlaylistSession session, Runnable save) {
        this.bridge = bridge;
        this.navidrome = navidrome;
        this.session = session;
        this.save = save;
    }

    Plan plan(Runnable guard) {
        NavidromeTarget target = navidrome.target();
        link().ifPresent(link -> adoptCreated(link, guard));

        Optional<String> knownId = link().map(PlaylistLink::playlistId).filter(id -> !id.isEmpty());
        NavidromePlaylistContent current = knownId.flatMap(this::readIfPresent).orElse(null);
        List<NavidromePlaylist> listed = current == null ? navidrome.getPlaylists() : List.of();
        PlaylistLink link;
        synchronized (bridge) {
            guard.run();
            if (current != null) {
                confirmUpdate(current);
            }
            link = link().orElse(null);
        }

        List<TrackMatch> matches = session.matches().stream()
                .sorted(Comparator.comparingInt(TrackMatch::position))
                .toList();
        List<NavidromeSong> songs = matches.stream()
                .filter(Matching::matchCounts)
                .map(TrackMatch::navidromeMatch)
                .toList();
        List<SpotifyTrack> undecided = matches.stream()
                .filter(Sync::isUndecided)
                .map(TrackMatch::spotifyTrack)
                .toList();
        List<SpotifyTrack> missing = matches.stream()
                .filter(match -> !Matching.matchCounts(match) && !isUndecided(match))
                .map(TrackMatch::spotifyTrack)
                .toList();

        SyncMode mode = current == null ? SyncMode.CREATE : SyncMode.UPDATE;
        String playlistName = current == null ? freeName(session.spotifyPlaylistName(), listed) : current.name();
        List<NavidromeSong> stored = current == null ? List.of() : current.songs();
        List<String> synced = current == null || link == null || link.syncedSongIds() == null
                ? List.of()
                : link.syncedSongIds();
        Difference difference = compare(stored, songs, synced);
        int shrinkCount = Math.max(0, stored.size() - songs.size());

        List<String> warnings = new ArrayList<>();
        List<SyncApproval> required = new ArrayList<>();
        if (current == null && knownId.isPresent()) {
            warnings.add("The playlist created earlier no longer exists in Navidrome. A new one would be created.");
            required.add(SyncApproval.RECREATE);
        }
        if (current == null && link != null && isPending(link, SyncMode.CREATE)) {
            warnings.add("An earlier creation of \"" + link.pending().playlistName()
                    + "\" is not confirmed. Check Navidrome: creating again may leave two playlists.");
            required.add(SyncApproval.CREATE_ANYWAY);
        }
        if (shrinkCount > 0) {
            warnings.add("The playlist would shrink by " + shrinkCount + " song(s)");
            required.add(SyncApproval.SHRINK);
        }
        if (!difference.manualRemovals().isEmpty()) {
            warnings.add(total(difference.manualRemovals()) + " song(s) added outside this app would be removed");
            required.add(SyncApproval.REMOVE_MANUAL);
        }
        if (!undecided.isEmpty()) {
            warnings.add(undecided.size() + " doubtful match(es) are undecided and left out");
        }
        if (!missing.isEmpty()) {
            warnings.add(missing.size() + " track(s) are missing and left out");
        }

        String blocked = null;
        if (current != null && !PlaylistLinks.sameUser(current.owner(), target.username())) {
            blocked = "The playlist belongs to another Navidrome user";
        } else if (current != null && current.readonly()) {
            blocked = "The playlist is read-only";
        } else if (songs.isEmpty()) {
            blocked = "No songs matched. Refusing to sync an empty playlist.";
        }

        List<String> currentIds = current == null ? null : ids(current.songs());
        String previewId = hash(Arrays.asList(
                target.url(),
                target.username().toLowerCase(Locale.ROOT),
                session.spotifyPlaylistId(),
                mode,
                link == null ? null : link.playlistId(),
                playlistName,
                currentIds,
                ids(songs)));

        SyncPreview preview = new SyncPreview(
                previewId,
                mode,
                current == null ? null : current.id(),
                playlistName,
                difference.toAdd(),
                difference.toRemove(),
                difference.toKeep(),
                total(difference.toAdd()),
                total(difference.toRemove()),
                total(difference.toKeep()),
                shrinkCount,
                difference.orderChanged(),
                difference.manualRemovals(),
                missing,
                undecided,
                required,
                blocked,
                warnings);
        return new Plan(preview, songs, link, currentIds, listed.stream().map(NavidromePlaylist::id).toList());
    }

    SyncResult write(Plan plan) {
        if (plan.preview().mode() == SyncMode.CREATE || plan.link() == null || plan.currentIds() == null) {
            return create(plan);
        }
        if (plan.currentIds().equals(ids(plan.songs()))) {
            settle(plan.link(), plan.currentIds());
            return result(plan, plan.preview().playlistId(), plan.currentIds(), SyncResult.Status.UNCHANGED);
        }
        return replace(plan);
    }

    void saveOrFail(String consequence) {
        try {
            save.run();
        } catch (RuntimeException e) {
            throw new BridgeException(
                    "Progress could not be saved: " + LidarrState.errorText(e) + ". " + consequence, 500);
        }
    }

    private Optional<PlaylistLink> link() {
        return bridge.link(session.spotifyPlaylistId());
    }

    private void confirmUpdate(NavidromePlaylistContent current) {
        link().filter(link -> isPending(link, SyncMode.UPDATE)
                        && current.id().equals(link.pending().playlistId())
                        && ids(current.songs()).equals(link.pending().songIds()))
                .ifPresent(link -> bridge.putLink(settled(link, link.playlistId(), link.pending().songIds())));
    }

    private boolean adoptCreated(PlaylistLink link, Runnable guard) {
        if (!isPending(link, SyncMode.CREATE)) {
            return false;
        }
        PendingWrite pending = link.pending();
        NavidromeTarget target = navidrome.target();
        Set<String> excluded = new HashSet<>(pending.knownPlaylistIds());
        bridge.getLinks().stream()
                .filter(other -> !other.equals(link) && PlaylistLinks.onTarget(other, target))
                .map(PlaylistLink::playlistId)
                .filter(Objects::nonNull)
                .forEach(excluded::add);
        List<String> found = new ArrayList<>();
        for (NavidromePlaylist listed : navidrome.getPlaylists()) {
            if (excluded.contains(listed.id()) || !isOurs(pending, listed.name(), listed.owner())) {
                continue;
            }
            readIfPresent(listed.id())
                    .filter(content -> isOurs(pending, content.name(), content.owner())
                            && ids(content.songs()).equals(pending.songIds()))
                    .ifPresent(content -> found.add(content.id()));
        }
        synchronized (bridge) {
            guard.run();
            if (found.size() != 1) {
                return false;
            }
            bridge.putLink(settled(link, found.getFirst(), pending.songIds()));
            return true;
        }
    }

    private boolean isOurs(PendingWrite pending, String name, String owner) {
        return name.equals(pending.playlistName()) && PlaylistLinks.sameUser(owner, navidrome.target().username());
    }

    private Optional<NavidromePlaylistContent> readIfPresent(String id) {
        try {
            return Optional.of(navidrome.getPlaylist(id));
        } catch (NavidromeException e) {
            if (e.notFound()) {
                return Optional.empty();
            }
            throw e;
        }
    }

    private SyncResult create(Plan plan) {
        PlaylistLink original = plan.link();
        PlaylistLink base = original != null
                ? original
                : PlaylistLinks.create(navidrome.target(), session.spotifyPlaylistId());
        List<String> songIds = ids(plan.songs());
        String playlistName = plan.preview().playlistName();
        PlaylistLink writing = withPending(base, new PendingWrite(PendingWrite.State.WRITING, SyncMode.CREATE, null,
                playlistName, songIds, plan.knownPlaylistIds()));
        saveBeforeWrite(original, writing);

        NavidromePlaylistContent created;
        try {
            created = navidrome.createPlaylist(playlistName, songIds);
        } catch (RuntimeException e) {
            if (isRefusal(e)) {
                throw refused(e, original, writing);
            }
            if (!adoptedAfterFailure(writing)) {
                throw new BridgeException(LidarrState.errorText(e) + ". It is not confirmed whether Navidrome created \""
                        + playlistName + "\". It is not sent again automatically.", 502);
            }
            String playlistId = link().orElseThrow().playlistId();
            saveOrFail("Navidrome created playlist " + playlistId + ".");
            return result(plan, playlistId, songIds, SyncResult.Status.SYNCED);
        }

        List<String> answered = ids(created.songs());
        PlaylistLink stored = settled(writing, created.id(), answered);
        synchronized (bridge) {
            bridge.putLink(stored);
            saveOrFail("Navidrome created playlist " + created.id() + ".");
        }
        return verify(plan, stored, answered);
    }

    private boolean adoptedAfterFailure(PlaylistLink writing) {
        try {
            return adoptCreated(writing, () -> {
            });
        } catch (RuntimeException e) {
            return false;
        }
    }

    private SyncResult replace(Plan plan) {
        PlaylistLink original = plan.link();
        String playlistId = plan.preview().playlistId();
        List<String> songIds = ids(plan.songs());
        PlaylistLink writing = withPending(original, new PendingWrite(PendingWrite.State.WRITING, SyncMode.UPDATE,
                playlistId, plan.preview().playlistName(), songIds, null));
        saveBeforeWrite(original, writing);

        NavidromePlaylistContent answered;
        try {
            answered = navidrome.replacePlaylistSongs(playlistId, songIds);
        } catch (RuntimeException e) {
            if (isRefusal(e)) {
                throw refused(e, original, writing);
            }
            if (!readSongIds(playlistId).map(songIds::equals).orElse(false)) {
                throw new BridgeException(LidarrState.errorText(e) + ". The update of playlist " + playlistId
                        + " is not confirmed. It is not sent again automatically.", 502);
            }
            settle(writing, songIds);
            return result(plan, playlistId, songIds, SyncResult.Status.SYNCED);
        }
        return verify(plan, writing, ids(answered.songs()));
    }

    private Optional<List<String>> readSongIds(String playlistId) {
        try {
            return Optional.of(ids(navidrome.getPlaylist(playlistId).songs()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private SyncResult verify(Plan plan, PlaylistLink link, List<String> answered) {
        String playlistId = link.playlistId();
        List<String> stored;
        try {
            stored = ids(navidrome.getPlaylist(playlistId).songs());
        } catch (RuntimeException e) {
            settle(link, answered);
            throw new BridgeException("Navidrome playlist " + playlistId
                    + " was written, but the result is not confirmed: " + LidarrState.errorText(e), 502);
        }
        settle(link, stored);
        return result(plan, playlistId, stored, SyncResult.Status.SYNCED);
    }

    private void saveBeforeWrite(PlaylistLink original, PlaylistLink writing) {
        synchronized (bridge) {
            bridge.putLink(writing);
            try {
                saveOrFail(NOTHING_WRITTEN);
            } catch (BridgeException e) {
                restore(original, writing);
                throw e;
            }
        }
    }

    private void restore(PlaylistLink original, PlaylistLink writing) {
        if (original == null) {
            bridge.removeLink(writing);
        } else {
            bridge.putLink(original);
        }
    }

    private BridgeException refused(RuntimeException error, PlaylistLink original, PlaylistLink writing) {
        String message = LidarrState.errorText(error) + ". Nothing was changed in Navidrome.";
        synchronized (bridge) {
            restore(original, writing);
            try {
                save.run();
            } catch (RuntimeException e) {
                return new BridgeException(message + " Progress could not be saved: " + LidarrState.errorText(e), 500);
            }
        }
        return new BridgeException(message, 502);
    }

    private void settle(PlaylistLink link, List<String> stored) {
        synchronized (bridge) {
            bridge.putLink(settled(link, link.playlistId(), stored));
            saveOrFail("Navidrome playlist " + link.playlistId() + " holds the new songs.");
        }
    }

    private SyncResult result(Plan plan, String playlistId, List<String> stored, SyncResult.Status status) {
        Map<String, Integer> wanted = count(ids(plan.songs()));
        Map<String, Integer> kept = count(stored);
        List<PreviewSong> dropped = pick(plan.songs(),
                id -> wanted.getOrDefault(id, 0) - kept.getOrDefault(id, 0));
        List<String> warnings = new ArrayList<>();
        if (!dropped.isEmpty()) {
            String names = dropped.stream()
                    .map(song -> song.title() + " - " + song.artist())
                    .collect(Collectors.joining("; "));
            warnings.add("Navidrome did not store " + total(dropped) + " song(s): " + names);
        }
        if (dropped.isEmpty() && !ids(plan.songs()).equals(stored)) {
            warnings.add("The songs stored by Navidrome differ from the songs that were sent");
        }
        List<SpotifyTrack> leftOut = Stream.concat(
                        plan.preview().missingTracks().stream(), plan.preview().undecidedTracks().stream())
                .toList();
        return new SyncResult(status, playlistId, plan.preview().playlistName(), session.tracks().size(),
                stored.size(), leftOut, dropped, warnings);
    }

    private static boolean isRefusal(RuntimeException error) {
        return error instanceof NavidromeException navidromeError
                && navidromeError.kind() == NavidromeException.Kind.NOT_APPLIED;
    }

    private static boolean isUndecided(TrackMatch match) {
        return Boolean.TRUE.equals(match.doubtful()) && match.userAccepted() == null;
    }

    private static boolean isPending(PlaylistLink link, SyncMode mode) {
        return link.pending() != null && link.pending().mode() == mode;
    }

    private static PlaylistLink withPending(PlaylistLink link, PendingWrite pending) {
        return new PlaylistLink(link.navidromeUrl(), link.username(), link.spotifyPlaylistId(), link.playlistId(),
                link.syncedSongIds(), pending);
    }

    private static PlaylistLink settled(PlaylistLink link, String playlistId, List<String> songIds) {
        return new PlaylistLink(link.navidromeUrl(), link.username(), link.spotifyPlaylistId(), playlistId,
                List.copyOf(songIds), null);
    }

    private static List<String> ids(List<NavidromeSong> songs) {
        return songs.stream().map(NavidromeSong::id).toList();
    }

    private static Map<String, Integer> count(List<String> ids) {
        Map<String, Integer> counts = new HashMap<>();
        ids.forEach(id -> counts.merge(id, 1, Integer::sum));
        return counts;
    }

    private static List<PreviewSong> pick(List<NavidromeSong> songs, ToIntFunction<String> amount) {
        Map<String, PreviewSong> picked = new LinkedHashMap<>();
        for (NavidromeSong song : songs) {
            int count = amount.applyAsInt(song.id());
            if (count > 0) {
                picked.putIfAbsent(song.id(), new PreviewSong(song.id(), song.title(), song.artist(), count));
            }
        }
        return List.copyOf(picked.values());
    }

    private static int total(List<PreviewSong> songs) {
        return songs.stream().mapToInt(PreviewSong::count).sum();
    }

    private static List<String> keptSequence(List<String> ids, Map<String, Integer> kept) {
        Map<String, Integer> left = new HashMap<>(kept);
        List<String> sequence = new ArrayList<>();
        for (String id : ids) {
            int remaining = left.getOrDefault(id, 0);
            left.put(id, remaining - 1);
            if (remaining > 0) {
                sequence.add(id);
            }
        }
        return sequence;
    }

    private static Difference compare(List<NavidromeSong> current, List<NavidromeSong> next, List<String> synced) {
        Map<String, Integer> have = count(ids(current));
        Map<String, Integer> want = count(ids(next));
        Map<String, Integer> ours = count(synced);
        ToIntFunction<String> had = id -> have.getOrDefault(id, 0);
        ToIntFunction<String> wanted = id -> want.getOrDefault(id, 0);
        List<PreviewSong> toKeep = pick(next, id -> Math.min(had.applyAsInt(id), wanted.applyAsInt(id)));
        Map<String, Integer> kept = toKeep.stream().collect(Collectors.toMap(PreviewSong::id, PreviewSong::count));
        return new Difference(
                pick(next, id -> wanted.applyAsInt(id) - had.applyAsInt(id)),
                pick(current, id -> had.applyAsInt(id) - wanted.applyAsInt(id)),
                toKeep,
                pick(current, id -> had.applyAsInt(id) - Math.max(wanted.applyAsInt(id), ours.getOrDefault(id, 0))),
                !keptSequence(ids(current), kept).equals(keptSequence(ids(next), kept)));
    }

    private static String freeName(String name, List<NavidromePlaylist> playlists) {
        Set<String> taken = playlists.stream().map(NavidromePlaylist::name).collect(Collectors.toSet());
        String candidate = name;
        for (int n = 1; taken.contains(candidate); n++) {
            candidate = n == 1 ? name + " (" + SUFFIX + ")" : name + " (" + SUFFIX + " " + n + ")";
        }
        return candidate;
    }

    private static String hash(List<Object> parts) {
        try {
            byte[] json = MAPPER.writeValueAsString(parts).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json));
        } catch (JsonProcessingException | NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
