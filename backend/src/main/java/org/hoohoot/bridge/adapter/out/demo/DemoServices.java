package org.hoohoot.bridge.adapter.out.demo;

import java.time.Duration;
import java.time.Instant;
import org.hoohoot.bridge.application.Connections;
import org.hoohoot.bridge.application.RunClock;

public final class DemoServices {

    private DemoServices() {
    }

    public static Connections.Demo create() {
        DemoNavidromeClient navidrome = new DemoNavidromeClient();
        return new Connections.Demo(new DemoSpotifyClient(), navidrome, new DemoLidarrClient(navidrome::addAlbum),
                new DemoMusicBrainzClient(), new DemoStore(), new RunClock() {
                    @Override
                    public Instant now() {
                        return Instant.now();
                    }

                    @Override
                    public void pause(Duration duration) {
                    }
                });
    }
}
