package org.hoohoot.bridge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PlaylistLinksTest {

    private static final NavidromeTarget TARGET = new NavidromeTarget("http://navidrome", "Listener");

    private static PlaylistSession legacy(String playlistId) {
        return new PlaylistSession("pl", "List", List.of(), null, List.of(), List.of(), List.of(), playlistId, null,
                null, null, null, null);
    }

    @Test
    void movesALegacyPlaylistIdIntoALinkOfTheTarget() {
        List<PlaylistLink> links = new ArrayList<>();

        PlaylistSession moved = PlaylistLinks.moveLegacyLink(links, legacy("n-1"), TARGET);

        assertNull(moved.navidromePlaylistId());
        assertEquals(List.of(new PlaylistLink("http://navidrome", "Listener", "pl", "n-1", null, null)), links);
    }

    @Test
    void keepsThePlaylistOfAnExistingLinkAndIgnoresTheCaseOfTheUser() {
        PlaylistLink known = new PlaylistLink("http://navidrome", "listener", "pl", "n-0", null, null);
        List<PlaylistLink> links = new ArrayList<>(List.of(known));

        PlaylistLinks.moveLegacyLink(links, legacy("n-1"), TARGET);

        assertEquals(List.of(known), links);
    }

    @Test
    void keepsUsersApartThatDifferInTheCaseOfAnAccentedLetter() {
        assertTrue(PlaylistLinks.sameUser("\u00c9mile", "\u00c9MILE"));
        assertFalse(PlaylistLinks.sameUser("\u00c9mile", "\u00e9mile"));
    }
}
