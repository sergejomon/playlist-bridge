package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrAlbum(
        int id,
        String title,
        String foreignAlbumId,
        int artistId,
        boolean monitored,
        int profileId,
        String releaseDate,
        LidarrAlbumStatistics statistics,
        LidarrArtist artist,
        List<LidarrRelease> releases) {
}
