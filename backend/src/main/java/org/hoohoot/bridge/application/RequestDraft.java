package org.hoohoot.bridge.application;

import java.util.function.Consumer;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.LidarrOptionIds;

final class RequestDraft {

    String musicbrainzId;
    String albumName;
    String artistName;
    String artistMbId;
    AlbumRequestStatus status;
    AlbumRequestStep step;
    LidarrOptionIds addArtist;
    Integer approvedArtistId;
    Boolean approvedExisting;
    Boolean artistAdded;
    Boolean monitorStarted;
    Integer lidarrArtistId;
    Integer lidarrAlbumId;
    Integer searchCommandId;
    String searchCompletedAt;
    Boolean seenInQueue;
    Integer trackFileCount;
    Integer totalTrackCount;
    String message;
    String readError;

    RequestDraft() {
    }

    private RequestDraft(AlbumRequest request) {
        musicbrainzId = request.musicbrainzId();
        albumName = request.albumName();
        artistName = request.artistName();
        artistMbId = request.artistMbId();
        status = request.status();
        step = request.step();
        addArtist = request.addArtist();
        approvedArtistId = request.approvedArtistId();
        approvedExisting = request.approvedExisting();
        artistAdded = request.artistAdded();
        monitorStarted = request.monitorStarted();
        lidarrArtistId = request.lidarrArtistId();
        lidarrAlbumId = request.lidarrAlbumId();
        searchCommandId = request.searchCommandId();
        searchCompletedAt = request.searchCompletedAt();
        seenInQueue = request.seenInQueue();
        trackFileCount = request.trackFileCount();
        totalTrackCount = request.totalTrackCount();
        message = request.message();
        readError = request.readError();
    }

    static AlbumRequest change(AlbumRequest request, Consumer<RequestDraft> changes) {
        RequestDraft draft = new RequestDraft(request);
        changes.accept(draft);
        return draft.build();
    }

    AlbumRequest build() {
        return new AlbumRequest(musicbrainzId, albumName, artistName, artistMbId, status, step, addArtist,
                approvedArtistId, approvedExisting, artistAdded, monitorStarted, lidarrArtistId, lidarrAlbumId,
                searchCommandId, searchCompletedAt, seenInQueue, trackFileCount, totalTrackCount, message, readError);
    }
}
