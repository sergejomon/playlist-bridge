package org.hoohoot.bridge.domain;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record TrackList(
        String musicbrainzId,
        String editionId,
        List<Edition> editions,
        List<Track> tracks,
        List<Song> songs) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Track(
            int disc,
            String number,
            String title,
            String artist,
            Integer lengthMs,
            List<SongMatch> matches) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SongMatch(
            String trackId,
            SongState state) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Song(
            String trackId,
            String name,
            SongState state) {
    }
}
