package org.hoohoot.bridge.application;

import static org.hoohoot.bridge.application.SpotifyFake.begin;
import static org.hoohoot.bridge.application.SpotifyFake.callback;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@QuarkusTest
class SpotifyAppLoginTest extends RouteTest {

    private SpotifyFake spotify;
    private Api cadence;

    @BeforeEach
    void fakeSpotify() {
        spotify = new SpotifyFake(world);
        cadence = tokenClient(createToken(api, "Cadence").body().path("token").asText());
    }

    @AfterEach
    void stopSpotify() {
        spotify.close();
    }

    private static boolean connected(Api client) {
        return client.get("/api/status").body().path("spotifyConnected").asBoolean();
    }

    private static void redirects(String location, Api.Reply reply) {
        expect(302, reply);
        assertEquals(location, reply.header("Location"));
    }

    @Test
    void endsALoginStartedWithATokenOnThePageForTheApp() {
        String nonce = begin(cadence);

        redirects("/spotify-connected", callback(api, nonce, spotify.grant()));

        assertTrue(connected(cadence));
        assertTrue(connected(api));
        expect(200, cadence.get("/api/playlists"));
    }

    @Test
    void endsALoginStartedInTheWebAppAsBefore() {
        begin(cadence);

        redirects("/", callback(api, begin(api), spotify.grant()));
    }

    @Test
    void showsTheFailureWhenALoginStartedWithATokenFails() {
        redirects("/spotify-failed", callback(api, begin(cadence), "error=access_denied"));

        assertFalse(connected(cadence));
    }

    @Test
    void refusesACallbackByAnotherSignedInUser() {
        String nonce = begin(cadence);
        Api other = api.as("uid-2", "other");

        redirects("/spotify-failed", callback(other, nonce, spotify.grant()));

        assertFalse(connected(cadence));
        assertFalse(connected(other));
        redirects("/spotify-connected", callback(api, nonce, spotify.grant()));
    }

    @Test
    void neverAcceptsTheCallbackFromAToken() {
        String nonce = begin(cadence);

        expect(403, callback(cadence, nonce, spotify.grant()));

        assertFalse(connected(cadence));
        redirects("/spotify-connected", callback(api, nonce, spotify.grant()));
    }
}
