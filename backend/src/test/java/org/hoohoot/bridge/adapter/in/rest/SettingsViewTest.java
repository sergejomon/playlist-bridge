package org.hoohoot.bridge.adapter.in.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.util.List;
import org.hoohoot.bridge.adapter.config.BridgeSettings;
import org.hoohoot.bridge.domain.LidarrSelection;
import org.junit.jupiter.api.Test;

class SettingsViewTest {

    @Test
    void hidesCredentialsInsideAUrl() {
        BridgeSettings settings = new BridgeSettings(URI.create("https://bridge.test"), null, List.of(), null,
                "http://lidarr", "key", "https://u:hidden@lidarr.test",
                new LidarrSelection("Music", "Lossless", "Standard"), "http://u:hidden@navidrome.test/music",
                "x-authentik-username", "someone@example.org");

        SettingsView view = SettingsView.of(settings, "listener");

        assertEquals("https://lidarr.test", view.lidarr().url());
        assertEquals("http://navidrome.test/music", view.navidrome().url());
    }
}
