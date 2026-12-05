package org.hoohoot.bridge.domain;

import java.util.List;
import java.util.Objects;

public final class ProgressValidation {

    private ProgressValidation() {
    }

    public static PlaylistSession session(PlaylistSession session) {
        if (session == null
                || session.spotifyPlaylistId() == null
                || session.spotifyPlaylistName() == null
                || session.tracks() == null
                || session.matches() == null
                || session.albumGroups() == null
                || session.albumRequests() == null) {
            throw new IllegalArgumentException("Invalid session");
        }
        return session;
    }

    public static PlaylistLink link(PlaylistLink link) {
        if (link == null
                || link.navidromeUrl() == null
                || link.username() == null
                || link.spotifyPlaylistId() == null
                || (link.syncedSongIds() != null && !isTextList(link.syncedSongIds()))
                || (link.pending() != null && !isPendingWrite(link.pending()))) {
            throw new IllegalArgumentException("Invalid progress");
        }
        return link;
    }

    public static SavedProgress progress(SavedProgress progress) {
        if (progress == null) {
            throw new IllegalArgumentException("Invalid progress");
        }
        if (progress.session() != null) {
            session(progress.session());
        }
        if (progress.otherSessions() != null) {
            progress.otherSessions().forEach(ProgressValidation::session);
        }
        if (progress.playlistLinks() != null) {
            progress.playlistLinks().forEach(ProgressValidation::link);
        }
        return progress;
    }

    private static boolean isTextList(List<String> values) {
        return values.stream().allMatch(Objects::nonNull);
    }

    private static boolean isPendingWrite(PendingWrite pending) {
        return pending.state() != null
                && pending.mode() != null
                && pending.playlistName() != null
                && pending.songIds() != null
                && isTextList(pending.songIds())
                && (pending.knownPlaylistIds() == null || isTextList(pending.knownPlaylistIds()));
    }
}
