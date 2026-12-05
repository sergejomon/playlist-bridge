package org.hoohoot.bridge.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.quarkus.test.junit.QuarkusTest;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.hoohoot.bridge.domain.LidarrFixtures;
import org.hoohoot.bridge.domain.SpotifyPlaylistTracks;
import org.junit.jupiter.api.Test;

@QuarkusTest
class RenamedUserTest extends RouteTest {

    private BridgeService bridgeOf(String username) {
        return accounts.of(new User("uid-1", username)).current(username).bridge();
    }

    private void seedOne() {
        seed(LidarrFixtures.session(List.of(LidarrFixtures.group("a", LidarrFixtures.candidate("rg-1"))), List.of(), 1));
    }

    @Test
    void refusesWritesOfTheBridgeThatWasReplaced() {
        seedOne();
        BridgeService old = bridgeOf("listener");
        BridgeService renamed = bridgeOf("renamed");
        assertNotSame(old, renamed);
        List<String> before = rows();

        Harness.refused(409, () -> old.skipAlbumGroup("a", true));
        Harness.refused(409, () -> old.openSession("pl"));
        Harness.refused(409, () -> old.removeSession("pl"));
        Harness.refused(409, () -> old.resume());

        assertEquals(before, rows());
        renamed.skipAlbumGroup("a", true);
    }

    @Test
    void doesNotSaveAnImportThatWasRunningWhenTheNameChanged() {
        Harness.Gate gate = new Harness.Gate();
        world.sharedSpotify.tracks = id -> {
            gate.run();
            return new SpotifyPlaylistTracks(FakeServices.ROAD_TRACKS, 0);
        };
        CompletableFuture<Api.Reply> importing = CompletableFuture.supplyAsync(
                () -> api.post("/api/import", importOf("other", "Other")));
        gate.awaitEntry();
        expect(200, api.as("uid-1", "renamed").get("/api/session"));
        gate.release();

        expect(409, importing.join());
        assertEquals(List.of(), saved().sessions());
    }

    @Test
    void keepsTheBridgeWhileAlbumsAreBeingRequested() {
        seedOne();
        String planId = api.get("/api/confirm-summary").body().path("planId").asText();
        Harness.Gate gate = new Harness.Gate();
        world.lidarr.hooks.put("addArtist", gate);
        BridgeService running = bridgeOf("listener");
        running.confirm(planId, Harness.NONE);
        gate.awaitEntry();

        assertSame(running, bridgeOf("renamed"));

        gate.release();
        running.waitForRun();
        assertNotSame(running, bridgeOf("renamed"));
    }
}
