package org.hoohoot.bridge.application;

import org.hoohoot.bridge.domain.LidarrClient;
import org.hoohoot.bridge.domain.LidarrSelection;
import org.hoohoot.bridge.domain.MusicBrainzClient;
import org.hoohoot.bridge.domain.NavidromeClient;
import org.hoohoot.bridge.domain.ProgressStore;
import org.hoohoot.bridge.domain.SpotifyClient;

public interface Connections {

    record Demo(SpotifyClient spotify, NavidromeClient navidrome, LidarrClient lidarr, MusicBrainzClient musicbrainz,
            ProgressStore store, RunClock clock) {
    }

    String publicUrl();

    SpotifyClient spotify();

    NavidromeClient navidrome(String username);

    LidarrClient lidarr();

    LidarrSelection lidarrSelection();

    MusicBrainzClient musicbrainz();

    ProgressStore store(String uid);

    boolean demoAvailable();

    Demo demo();
}
