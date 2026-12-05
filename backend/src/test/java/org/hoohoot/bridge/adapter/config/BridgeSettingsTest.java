package org.hoohoot.bridge.adapter.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class BridgeSettingsTest {

    private static Map<String, String> complete() {
        return new HashMap<>(Map.of(
                "bridge.public-url", "https://bridge.test",
                "bridge.trusted-proxies", "10.69.0.0/16, 192.168.1.7",
                "lidarr.url", "http://lidarr:8686",
                "lidarr.api-key", "key-secret",
                "lidarr.public-url", "https://lidarr.test",
                "lidarr.root-folder", "/media/Music",
                "lidarr.quality-profile", "Lossless",
                "lidarr.metadata-profile", "Standard",
                "navidrome.url", "http://navidrome:8080",
                "musicbrainz.contact", "someone@example.org"));
    }

    private static BridgeSettings read(Map<String, String> values, String host) {
        return BridgeSettings.read(name -> Optional.ofNullable(values.get(name)), host);
    }

    private static String refusal(Map<String, String> values, String host) {
        return assertThrows(IllegalStateException.class, () -> read(values, host)).getMessage();
    }

    @Test
    void readsACompleteEnvironment() {
        BridgeSettings settings = read(complete(), "0.0.0.0");

        assertEquals("x-authentik-username", settings.navidromeUserHeader());
        assertFalse(settings.toString().contains("key-secret"));
    }

    @ParameterizedTest
    @CsvSource({"10.69.4.1,true", "10.70.0.1,false", "192.168.1.7,true", "192.168.1.8,false", "::1,false",
        "::ffff:10.69.0.2,true"})
    void trustsOnlyTheListedNetworks(String peer, boolean trusted) {
        assertEquals(trusted, read(complete(), "0.0.0.0").trusts(InetAddress.ofLiteral(peer)));
    }

    @Test
    void takesTheApiAddressWhenItIsSet() {
        Map<String, String> values = complete();
        assertNull(read(values, "0.0.0.0").apiUrl());

        values.put("bridge.api-url", "https://api.bridge.test");

        assertEquals(URI.create("https://api.bridge.test"), read(values, "0.0.0.0").apiUrl());
    }

    @Test
    void namesEveryMissingVariable() {
        Map<String, String> values = complete();
        values.remove("lidarr.api-key");
        values.put("musicbrainz.contact", " ");

        assertEquals("Set these variables: LIDARR_API_KEY, MUSICBRAINZ_CONTACT.", refusal(values, "0.0.0.0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"bridge.public-url", "bridge.api-url", "lidarr.url", "navidrome.url"})
    void refusesAnAddressThatIsNotHttp(String name) {
        Map<String, String> values = complete();
        values.put(name, "ftp://somewhere");

        assertTrue(refusal(values, "0.0.0.0").startsWith("Fix these variables: "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"everyone", "10.0.0.0/33", ","})
    void refusesAnInvalidProxyList(String proxies) {
        Map<String, String> values = complete();
        values.put("bridge.trusted-proxies", proxies);

        assertEquals("Fix these variables: BRIDGE_TRUSTED_PROXIES.", refusal(values, "0.0.0.0"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "localhost", "::1"})
    void allowsALocalUserOnLoopbackWithoutProxies(String host) {
        Map<String, String> values = complete();
        values.remove("bridge.trusted-proxies");
        values.put("bridge.dev-user", "local");

        assertEquals("local", read(values, host).devUser());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0.0.0", "192.168.1.7", "::"})
    void refusesALocalUserOffLoopback(String host) {
        Map<String, String> values = complete();
        values.put("bridge.dev-user", "local");

        assertEquals("Fix these variables: BRIDGE_DEV_USER.", refusal(values, host));
    }
}
