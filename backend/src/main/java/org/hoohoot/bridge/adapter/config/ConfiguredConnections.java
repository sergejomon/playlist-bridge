package org.hoohoot.bridge.adapter.config;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.hoohoot.bridge.adapter.out.demo.DemoServices;
import org.hoohoot.bridge.adapter.out.lidarr.LidarrApiClient;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzApiClient;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzRateLimiter;
import org.hoohoot.bridge.adapter.out.navidrome.NavidromeSubsonicClient;
import org.hoohoot.bridge.adapter.out.spotify.SpotifyRelayClient;
import org.hoohoot.bridge.application.Connections;
import org.hoohoot.bridge.domain.LidarrClient;
import org.hoohoot.bridge.domain.LidarrSelection;
import org.hoohoot.bridge.domain.MusicBrainzClient;
import org.hoohoot.bridge.domain.NavidromeClient;
import org.hoohoot.bridge.domain.ProgressStore;
import org.hoohoot.bridge.domain.ProgressStores;
import org.hoohoot.bridge.domain.SpotifyClient;

@ApplicationScoped
public class ConfiguredConnections implements Connections {

    @Inject
    BridgeSettings settings;

    @Inject
    ProgressStores stores;

    @Inject
    MusicBrainzRateLimiter limiter;

    private LidarrClient lidarr;
    private MusicBrainzClient musicbrainz;

    @Override
    public String publicUrl() {
        return settings.publicUrl().toString();
    }

    @Override
    public SpotifyClient spotify() {
        return new SpotifyRelayClient();
    }

    @Override
    public NavidromeClient navidrome(String username) {
        return new NavidromeSubsonicClient(settings.navidromeUrl(), settings.navidromeUserHeader(), username);
    }

    @Override
    public synchronized LidarrClient lidarr() {
        if (lidarr == null) {
            lidarr = new LidarrApiClient(settings.lidarrUrl(), settings.lidarrApiKey());
        }
        return lidarr;
    }

    @Override
    public LidarrSelection lidarrSelection() {
        return settings.lidarrSelection();
    }

    @Override
    public synchronized MusicBrainzClient musicbrainz() {
        if (musicbrainz == null) {
            musicbrainz = new MusicBrainzApiClient(settings.musicbrainzContact(), limiter);
        }
        return musicbrainz;
    }

    @Override
    public ProgressStore store(String uid) {
        return stores.forUser(uid);
    }

    @Override
    public boolean demoAvailable() {
        return settings.devUser() != null;
    }

    @Override
    public Demo demo() {
        return DemoServices.create();
    }
}
