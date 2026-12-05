package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record MusicBrainzReleaseGroup(
        String id,
        String title,
        String artistCredit,
        String primaryType,
        List<String> secondaryTypes,
        String firstReleaseDate,
        List<String> recordings) {
}
