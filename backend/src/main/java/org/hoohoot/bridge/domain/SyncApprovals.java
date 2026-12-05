package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record SyncApprovals(
        Boolean recreate,
        Boolean shrink,
        Boolean removeManual,
        Boolean createAnyway) {
}
