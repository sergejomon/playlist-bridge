package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record LidarrRootFolder(
        int id,
        String name,
        String path,
        boolean accessible,
        Long freeSpace) {
}
