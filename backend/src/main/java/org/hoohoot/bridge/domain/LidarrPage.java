package org.hoohoot.bridge.domain;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

public record LidarrPage(String url) {

    public static LidarrPage of(String publicUrl, boolean albumInLidarr, String releaseGroupId) {
        String base = publicUrl.replaceAll("/+$", "");
        String id = URLEncoder.encode(releaseGroupId, StandardCharsets.UTF_8).replace("+", "%20");
        return new LidarrPage(base + (albumInLidarr ? "/album/" : "/add/search?term=lidarr:") + id);
    }
}
