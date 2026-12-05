package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlannedArtist(
        String artistMbId,
        String artistName,
        RootFolder rootFolder,
        NamedId qualityProfile,
        NamedId metadataProfile) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RootFolder(
            int id,
            String path) {
    }
}
