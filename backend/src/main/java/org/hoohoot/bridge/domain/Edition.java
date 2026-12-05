package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Edition(
        String id,
        String title,
        String date,
        String country,
        String format,
        Integer trackCount,
        boolean official) {
}
