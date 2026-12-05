package org.hoohoot.bridge.domain;

import java.util.List;
import java.util.Optional;

public interface MusicBrainzClient {

    List<AlbumCandidate> searchByIsrc(String isrc);

    List<AlbumCandidate> searchRecordings(String artist, String title);

    List<AlbumCandidate> searchReleaseGroups(String artist, String album);

    List<AlbumCandidate> getArtistReleaseGroups(String artist);

    Optional<AlbumCandidate> getReleaseGroup(String releaseGroupId);

    Optional<AlbumCandidate> getReleaseGroupOfRelease(String releaseId);

    List<Edition> getEditions(String releaseGroupId);

    List<ReleaseTrack> getReleaseTracks(String editionId);
}
