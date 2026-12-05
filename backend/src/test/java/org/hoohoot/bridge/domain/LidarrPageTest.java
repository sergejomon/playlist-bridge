package org.hoohoot.bridge.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class LidarrPageTest {

    @Test
    void linksToTheAlbumLidarrHas() {
        assertEquals("https://lidarr.test/base/album/rg-1",
                LidarrPage.of("https://lidarr.test/base/", true, "rg-1").url());
    }

    @Test
    void linksToTheAddSearchOtherwise() {
        assertEquals("https://lidarr.test/add/search?term=lidarr:rg-1",
                LidarrPage.of("https://lidarr.test", false, "rg-1").url());
    }
}
