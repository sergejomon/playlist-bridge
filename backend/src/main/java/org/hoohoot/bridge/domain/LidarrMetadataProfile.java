package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrMetadataProfile(
        int id,
        String name,
        List<PrimaryAlbumType> primaryAlbumTypes,
        List<SecondaryAlbumType> secondaryAlbumTypes,
        List<ReleaseStatus> releaseStatuses) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PrimaryAlbumType(
            NamedId albumType,
            boolean allowed) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SecondaryAlbumType(
            NamedId albumType,
            boolean allowed) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ReleaseStatus(
            NamedId releaseStatus,
            boolean allowed) {
    }
}
