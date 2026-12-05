package org.hoohoot.bridge.application;

public record PlaylistAddress(String playlistId) {

    public static final PlaylistAddress ACTIVE = new PlaylistAddress(null);
}
