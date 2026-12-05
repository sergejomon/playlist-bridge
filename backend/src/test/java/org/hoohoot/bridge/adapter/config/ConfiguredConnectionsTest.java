package org.hoohoot.bridge.adapter.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.quarkus.test.junit.QuarkusTest;
import java.util.Map;
import java.util.Optional;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;
import org.junit.jupiter.api.Test;

@QuarkusTest
class ConfiguredConnectionsTest {

    @Test
    void reachesNavidromeAsTheUserAndLidarrWithTheServerKey() {
        try (FakeHttpServer server = new FakeHttpServer()) {
            server.answer(request -> request.path().startsWith("/api/")
                    ? FakeHttpServer.Reply.ok("[]")
                    : FakeHttpServer.Reply.ok("{\"subsonic-response\":{\"status\":\"ok\"}}"));
            Map<String, String> values = Map.of(
                    "bridge.public-url", "https://bridge.test",
                    "bridge.trusted-proxies", "127.0.0.1",
                    "lidarr.url", server.url(),
                    "lidarr.api-key", "key-1",
                    "lidarr.public-url", "https://lidarr.test",
                    "lidarr.root-folder", "Music",
                    "lidarr.quality-profile", "Lossless",
                    "lidarr.metadata-profile", "Standard",
                    "navidrome.url", server.url(),
                    "musicbrainz.contact", "someone@example.org");
            ConfiguredConnections connections = new ConfiguredConnections();
            connections.settings = BridgeSettings.read(name -> Optional.ofNullable(values.get(name)), "0.0.0.0");

            connections.navidrome("listener").testConnection();
            assertEquals("listener", server.last().header("x-authentik-username"));
            connections.lidarr().getRootFolders();
            assertEquals("key-1", server.last().header("X-Api-Key"));
            assertSame(connections.lidarr(), connections.lidarr());
        }
    }
}
