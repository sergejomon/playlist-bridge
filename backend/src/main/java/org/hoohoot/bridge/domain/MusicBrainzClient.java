package org.hoohoot.bridge.domain;

import java.util.List;

public interface MusicBrainzClient {

    List<AlbumCandidate> searchByIsrc(String isrc);

    List<AlbumCandidate> searchRecordings(String artist, String title);

    List<AlbumCandidate> searchReleaseGroups(String artist, String album);

    List<Edition> getEditions(String releaseGroupId);

    List<ReleaseTrack> getReleaseTracks(String editionId);
}
