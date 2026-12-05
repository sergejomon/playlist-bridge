package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AppConfig(
        Lidarr lidarr,
        Navidrome navidrome,
        Spotify spotify,
        boolean demo) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Lidarr(
            String url,
            String apiKey,
            String authentikUsername,
            String authentikAppPassword) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Navidrome(
            String url,
            String username,
            String password) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Spotify(
            String clientId) {
    }
}
