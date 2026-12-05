package org.hoohoot.bridge.domain;

public record AlbumOwner(String mbId, String name, String reason) {

    public static final String VARIOUS_ARTISTS_MBID = "89ad4ac3-39f7-470e-963a-56509c546377";
    static final String VARIOUS_ARTISTS_NAME = "Various Artists";
    private static final String VARIOUS_ARTISTS = "This is a \"Various Artists\" compilation, which the app cannot request. Choose another release or skip it.";
    private static final String UNKNOWN_TO_LIDARR = "Lidarr does not know this release. Choose another release or skip it.";
    private static final String NOT_LOOKED_UP = "Lidarr could not look up this release. Refresh to try again.";

    public static AlbumOwner find(AlbumCandidate candidate, LidarrClient lidarr) {
        if (Text.present(candidate.artistMbId()) && Text.present(candidate.artist())) {
            return known(candidate.artistMbId(), candidate.artist());
        }
        if (VARIOUS_ARTISTS_NAME.equals(candidate.artist())) {
            return unknown(VARIOUS_ARTISTS);
        }
        LidarrArtist artist;
        try {
            artist = lidarr.lookupAlbum(candidate.musicbrainzId()).map(LidarrAlbum::artist).orElse(null);
        } catch (LidarrException e) {
            if (e.kind() == LidarrException.Kind.AUTHENTICATION) {
                throw e;
            }
            return unknown(NOT_LOOKED_UP);
        } catch (RuntimeException e) {
            return unknown(NOT_LOOKED_UP);
        }
        if (artist == null || !Text.present(artist.foreignArtistId()) || !Text.present(artist.artistName())) {
            return unknown(UNKNOWN_TO_LIDARR);
        }
        if (VARIOUS_ARTISTS_MBID.equals(artist.foreignArtistId())) {
            return unknown(VARIOUS_ARTISTS);
        }
        return known(artist.foreignArtistId(), artist.artistName());
    }

    private static AlbumOwner known(String mbId, String name) {
        return new AlbumOwner(mbId, name, null);
    }

    private static AlbumOwner unknown(String reason) {
        return new AlbumOwner(null, null, reason);
    }
}
