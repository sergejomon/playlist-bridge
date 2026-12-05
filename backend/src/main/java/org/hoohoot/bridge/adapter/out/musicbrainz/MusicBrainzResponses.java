package org.hoohoot.bridge.adapter.out.musicbrainz;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

final class MusicBrainzResponses {

    private MusicBrainzResponses() {
    }

    record Artist(String id, String name) {
    }

    record ArtistCredit(String name, String joinphrase, Artist artist) {
    }

    record ReleaseGroup(
            String id,
            String title,
            @JsonProperty("primary-type") String primaryType,
            @JsonProperty("secondary-types") List<String> secondaryTypes,
            @JsonProperty("first-release-date") String firstReleaseDate,
            @JsonProperty("artist-credit") List<ArtistCredit> artistCredit) {
    }

    record Release(
            String status,
            @JsonProperty("release-group") ReleaseGroup releaseGroup,
            @JsonProperty("artist-credit") List<ArtistCredit> artistCredit) {
    }

    record Recording(List<Release> releases, @JsonProperty("artist-credit") List<ArtistCredit> artistCredit) {
    }

    record RecordingSearch(Integer count, List<Recording> recordings) {
    }

    record ReleaseGroupSearch(
            @JsonProperty("release-group-count") Integer count,
            @JsonProperty("release-groups") List<ReleaseGroup> releaseGroups) {
    }

    record ArtistSearch(List<Artist> artists) {
    }

    record EditionMedium(String format, @JsonProperty("track-count") Integer trackCount) {
    }

    record EditionRelease(
            String id,
            String title,
            String date,
            String country,
            String status,
            List<EditionMedium> media) {
    }

    record EditionList(List<EditionRelease> releases) {
    }

    record TrackRecording(
            String title,
            Integer length,
            List<String> isrcs,
            @JsonProperty("artist-credit") List<ArtistCredit> artistCredit) {
    }

    record Track(
            String number,
            String title,
            Integer length,
            @JsonProperty("artist-credit") List<ArtistCredit> artistCredit,
            TrackRecording recording) {
    }

    record Medium(Integer position, List<Track> tracks) {
    }

    record ReleaseDetail(List<Medium> media) {
    }
}
