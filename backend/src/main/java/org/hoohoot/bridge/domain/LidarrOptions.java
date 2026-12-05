package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrOptions(
        List<LidarrRootFolder> rootFolders,
        List<LidarrQualityProfile> qualityProfiles,
        List<LidarrMetadataProfile> metadataProfiles) {
}
