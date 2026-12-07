package org.hoohoot.bridge.application;

import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Alternative;
import org.hoohoot.bridge.adapter.config.ConfiguredConnections;
import org.hoohoot.bridge.domain.LidarrClient;
import org.hoohoot.bridge.domain.MusicBrainzClient;
import org.hoohoot.bridge.domain.NavidromeClient;
import org.hoohoot.bridge.domain.SpotifyClient;

@Alternative
@Priority(1)
@ApplicationScoped
public class TestConnections extends ConfiguredConnections {

    private volatile World world = new World();

    World world() {
        return world;
    }

    World reset() {
        world = new World();
        return world;
    }

    @Override
    public boolean demoAvailable() {
        return world.demoAvailable;
    }

    @Override
    public SpotifyClient spotify() {
        return world.spotify.get();
    }

    @Override
    public NavidromeClient navidrome(String username) {
        world.navidromeUsers.add(username);
        return world.navidrome;
    }

    @Override
    public LidarrClient lidarr() {
        return world.lidarr;
    }

    @Override
    public MusicBrainzClient musicbrainz() {
        return world.musicbrainz;
    }
}
