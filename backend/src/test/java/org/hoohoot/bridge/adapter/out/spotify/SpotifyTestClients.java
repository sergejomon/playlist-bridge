package org.hoohoot.bridge.adapter.out.spotify;

import java.net.URI;
import java.time.InstantSource;
import org.hoohoot.bridge.domain.SpotifyClient;

public final class SpotifyTestClients {

    private SpotifyTestClients() {
    }

    public static SpotifyClient at(String url, InstantSource clock) {
        return new SpotifyRelayClient(URI.create(url), clock, milliseconds -> {
        });
    }
}
