package org.hoohoot.bridge.application;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;
import org.hoohoot.bridge.adapter.out.spotify.SpotifyTestClients;

final class SpotifyFake implements AutoCloseable {

    static final String CALLBACK = "/api/spotify/callback/";

    final FakeHttpServer server = new FakeHttpServer();
    final String accessToken = "access-" + UUID.randomUUID();
    final String refreshToken = "refresh-" + UUID.randomUUID();
    private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);
    private final InstantSource clock = () -> Instant.now().plus(offset.get());

    SpotifyFake(World world) {
        server.answer(request -> FakeHttpServer.Reply.ok("{\"items\":[],\"next\":null}"));
        world.spotify = () -> SpotifyTestClients.at(server.url(), clock);
    }

    void advance(Duration duration) {
        offset.updateAndGet(current -> current.plus(duration));
    }

    static String begin(Api api) {
        String state = api.get("/api/spotify/auth-url").body().path("state").asText();
        return state.substring(state.indexOf(CALLBACK) + CALLBACK.length(), state.lastIndexOf('/'));
    }

    String grant() {
        return "access_token=" + accessToken + "&expires_in=3600&refresh_token=" + refreshToken;
    }

    static Api.Reply callback(Api api, String nonce, String query) {
        return api.get(CALLBACK + nonce + "/oauth.html?" + query);
    }

    Api.Reply logIn(Api api) {
        return callback(api, begin(api), grant());
    }

    @Override
    public void close() {
        server.close();
    }
}
