package org.hoohoot.bridge.domain;

import java.util.List;

public interface NavidromeClient extends SongSearch {

    NavidromeTarget target();

    List<NavidromeSong> getAlbumSongs(String albumId);

    List<NavidromePlaylist> getPlaylists();

    NavidromePlaylistContent getPlaylist(String id);

    NavidromePlaylistContent createPlaylist(String name, List<String> songIds);

    NavidromePlaylistContent replacePlaylistSongs(String id, List<String> songIds);

    boolean testConnection();
}
