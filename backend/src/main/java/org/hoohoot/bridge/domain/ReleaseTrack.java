package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReleaseTrack(
        int disc,
        String number,
        String title,
        String artist,
        Integer lengthMs,
        List<String> isrcs) {
}
