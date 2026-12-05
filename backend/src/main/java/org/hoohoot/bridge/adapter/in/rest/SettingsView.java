package org.hoohoot.bridge.adapter.in.rest;

import java.net.URI;
import org.hoohoot.bridge.adapter.config.BridgeSettings;

public record SettingsView(Lidarr lidarr, Navidrome navidrome, Spotify spotify, Environment environment) {

    private static final String SPOTIFY_CLIENT_ID = "848082790c32436d8a0405fddca0aa18";

    public record Lidarr(String url, String authentikUsername, boolean hasApiKey, boolean hasAppPassword) {
    }

    public record Navidrome(String url, String username, boolean hasPassword) {
    }

    public record Spotify(String clientId) {
    }

    public record Environment(boolean lidarrApiKey, boolean authentikAppPassword, boolean navidromePassword) {
    }

    static SettingsView of(BridgeSettings settings, String username) {
        return new SettingsView(
                new Lidarr(withoutCredentials(settings.lidarrPublicUrl()), "", true, false),
                new Navidrome(withoutCredentials(settings.navidromeUrl()), username, false),
                new Spotify(SPOTIFY_CLIENT_ID),
                new Environment(true, false, false));
    }

    private static String withoutCredentials(String url) {
        URI parsed = URI.create(url);
        String credentials = parsed.getRawUserInfo();
        return credentials == null ? url : url.replace(credentials + "@", "");
    }
}
