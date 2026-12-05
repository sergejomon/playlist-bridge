package org.hoohoot.bridge.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class FakeLidarr implements LidarrClient {

    final List<LidarrRootFolder> rootFolders = new ArrayList<>(List.of(new LidarrRootFolder(1, "Music", "/music/", true, null)));
    final List<LidarrQualityProfile> qualityProfiles = new ArrayList<>(List.of(new LidarrQualityProfile(2, "Lossless")));
    final List<LidarrMetadataProfile> metadataProfiles = new ArrayList<>(List.of(
            LidarrFixtures.metadataProfile(1, "Own", "Album", "EP"),
            LidarrFixtures.metadataProfile(3, "Chosen", "Album")));
    final List<LidarrArtist> artists = new ArrayList<>();
    final List<LidarrAlbum> albums = new ArrayList<>();
    final List<LidarrQueueItem> queue = new ArrayList<>();
    final Map<String, LidarrAlbum> lookups = new HashMap<>();
    final List<String> writes = new ArrayList<>();
    final List<String> calls = new ArrayList<>();
    final Map<String, LidarrException.Kind> failures = new HashMap<>();
    String brokenArtist;

    private void called(String method) {
        calls.add(method);
        LidarrException.Kind kind = failures.remove(method);
        if (kind != null) {
            throw new LidarrException("fake " + method, kind);
        }
    }

    private UnsupportedOperationException write(String method) {
        writes.add(method);
        return new UnsupportedOperationException(method);
    }

    @Override
    public boolean testConnection() {
        return true;
    }

    @Override
    public List<LidarrRootFolder> getRootFolders() {
        called("getRootFolders");
        return List.copyOf(rootFolders);
    }

    @Override
    public List<LidarrQualityProfile> getQualityProfiles() {
        called("getQualityProfiles");
        return List.copyOf(qualityProfiles);
    }

    @Override
    public List<LidarrMetadataProfile> getMetadataProfiles() {
        called("getMetadataProfiles");
        return List.copyOf(metadataProfiles);
    }

    @Override
    public LidarrArtist getArtist(int artistId) {
        called("getArtist");
        return artists.stream().filter(a -> a.id() == artistId).findFirst().orElseThrow();
    }

    @Override
    public Optional<LidarrArtist> getArtistByMbId(String mbId) {
        called("getArtistByMbId");
        if (mbId.equals(brokenArtist)) {
            throw new IllegalStateException("no answer");
        }
        return artists.stream().filter(a -> a.foreignArtistId().equals(mbId)).findFirst();
    }

    @Override
    public LidarrArtist addArtist(LidarrNewArtist artist) {
        throw write("addArtist");
    }

    @Override
    public List<LidarrAlbum> getAlbumsByArtist(int artistId) {
        called("getAlbumsByArtist");
        return albums.stream().filter(a -> a.artistId() == artistId).toList();
    }

    @Override
    public Optional<LidarrAlbum> lookupAlbum(String mbId) {
        called("lookupAlbum");
        return Optional.ofNullable(lookups.get(mbId));
    }

    @Override
    public void setAlbumMonitored(List<Integer> albumIds, boolean monitored) {
        throw write("setAlbumMonitored");
    }

    @Override
    public LidarrCommand searchAlbums(List<Integer> albumIds) {
        throw write("searchAlbums");
    }

    @Override
    public List<LidarrQueueItem> getQueue() {
        called("getQueue");
        return List.copyOf(queue);
    }

    @Override
    public LidarrCommand getCommand(int commandId) {
        throw new UnsupportedOperationException("getCommand");
    }

    @Override
    public LidarrAlbum getAlbum(int albumId) {
        called("getAlbum");
        return albums.stream().filter(a -> a.id() == albumId).findFirst().orElseThrow();
    }
}
