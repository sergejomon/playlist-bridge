package org.hoohoot.bridge.application;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import org.hoohoot.bridge.domain.SpotifyClient;

final class World {

    final FakeLidarr lidarr = new FakeLidarr();
    final FakeServices.Navidrome navidrome = new FakeServices.Navidrome();
    final FakeServices.MusicBrainz musicbrainz = new FakeServices.MusicBrainz();
    final FakeServices.Spotify sharedSpotify = new FakeServices.Spotify();
    final List<String> navidromeUsers = new CopyOnWriteArrayList<>();
    volatile boolean demoAvailable = true;
    volatile Supplier<SpotifyClient> spotify = () -> sharedSpotify;
}
