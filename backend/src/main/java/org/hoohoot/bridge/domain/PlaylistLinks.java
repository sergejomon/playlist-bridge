package org.hoohoot.bridge.domain;

import java.util.List;
import java.util.Optional;

public final class PlaylistLinks {

    private PlaylistLinks() {
    }

    public static boolean sameUser(String a, String b) {
        return foldAscii(a).equals(foldAscii(b));
    }

    private static String foldAscii(String name) {
        return name.codePoints()
                .map(c -> c >= 'A' && c <= 'Z' ? c - 'A' + 'a' : c)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
                .toString();
    }

    public static boolean onTarget(PlaylistLink link, NavidromeTarget target) {
        return link.navidromeUrl().equals(target.url()) && sameUser(link.username(), target.username());
    }

    public static Optional<PlaylistLink> find(List<PlaylistLink> links, NavidromeTarget target, String spotifyPlaylistId) {
        return links.stream()
                .filter(link -> onTarget(link, target) && link.spotifyPlaylistId().equals(spotifyPlaylistId))
                .findFirst();
    }

    public static PlaylistLink create(NavidromeTarget target, String spotifyPlaylistId) {
        return new PlaylistLink(target.url(), target.username(), spotifyPlaylistId, null, null, null);
    }

    public static PlaylistSession moveLegacyLink(List<PlaylistLink> links, PlaylistSession session, NavidromeTarget target) {
        String playlistId = session.navidromePlaylistId();
        PlaylistSession moved = new PlaylistSession(session.spotifyPlaylistId(), session.spotifyPlaylistName(),
                session.tracks(), session.skippedCount(), session.matches(), session.albumGroups(),
                session.albumRequests(), null, session.lidarrRootFolderId(), session.lidarrQualityProfileId(),
                session.lidarrMetadataProfileId(), session.confirmedAt(), session.awaitingGroupIds());
        if (!Text.present(playlistId)) {
            return moved;
        }
        Optional<PlaylistLink> link = find(links, target, session.spotifyPlaylistId());
        if (link.isEmpty()) {
            links.add(withPlaylistId(create(target, session.spotifyPlaylistId()), playlistId));
        } else if (link.get().playlistId() == null) {
            links.set(links.indexOf(link.get()), withPlaylistId(link.get(), playlistId));
        }
        return moved;
    }

    private static PlaylistLink withPlaylistId(PlaylistLink link, String playlistId) {
        return new PlaylistLink(link.navidromeUrl(), link.username(), link.spotifyPlaylistId(), playlistId,
                link.syncedSongIds(), link.pending());
    }
}
