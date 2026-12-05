package org.hoohoot.bridge.domain;

import java.util.List;
import java.util.Optional;

public interface LidarrClient {

    boolean testConnection();

    List<LidarrRootFolder> getRootFolders();

    List<LidarrQualityProfile> getQualityProfiles();

    List<LidarrMetadataProfile> getMetadataProfiles();

    LidarrArtist getArtist(int artistId);

    Optional<LidarrArtist> getArtistByMbId(String mbId);

    LidarrArtist addArtist(LidarrNewArtist artist);

    List<LidarrAlbum> getAlbumsByArtist(int artistId);

    Optional<LidarrAlbum> lookupAlbum(String mbId);

    void setAlbumMonitored(List<Integer> albumIds, boolean monitored);

    LidarrCommand searchAlbums(List<Integer> albumIds);

    List<LidarrQueueItem> getQueue();

    LidarrCommand getCommand(int commandId);

    LidarrAlbum getAlbum(int albumId);
}
