package org.hoohoot.bridge.application;

import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.AlbumRequestStatus;
import org.hoohoot.bridge.domain.AlbumRequestStep;
import org.hoohoot.bridge.domain.Approvals;
import org.hoohoot.bridge.domain.ConfirmSummary;
import org.hoohoot.bridge.domain.LidarrOptionIds;
import org.hoohoot.bridge.domain.PlanAction;
import org.hoohoot.bridge.domain.PlannedAlbum;

final class AlbumRequests {

    private static final String SEARCH_UNKNOWN =
            "It is unknown whether Lidarr received the search. It is not sent again automatically.";
    private static final String APPROVAL_REQUIRED = "Approval is required before this album is requested";

    private AlbumRequests() {
    }

    static String searchUnknown() {
        return SEARCH_UNKNOWN;
    }

    static AlbumRequest create(PlannedAlbum planned, ConfirmSummary summary, Approvals approvals) {
        Integer approvedArtistId = planned.lidarrArtistId() != null
                && approvals.unmonitoredArtists().contains(planned.lidarrArtistId()) ? planned.lidarrArtistId() : null;
        boolean approvedExisting = approvals.existingAlbums().contains(planned.musicbrainzId());
        RequestDraft draft = new RequestDraft();
        draft.musicbrainzId = planned.musicbrainzId();
        draft.albumName = planned.albumName();
        draft.artistName = planned.artistName();
        draft.artistMbId = planned.artistMbId();
        draft.status = AlbumRequestStatus.PENDING;
        draft.step = AlbumRequestStep.QUEUED;
        draft.approvedArtistId = approvedArtistId;
        draft.approvedExisting = approvedExisting;
        draft.lidarrArtistId = planned.lidarrArtistId();
        draft.lidarrAlbumId = planned.lidarrAlbumId();
        draft.trackFileCount = planned.trackFileCount();
        draft.totalTrackCount = planned.totalTrackCount();
        if (planned.action() == PlanAction.ADD_ARTIST_AND_SEARCH) {
            summary.artistsToAdd().stream()
                    .filter(artist -> artist.artistMbId().equals(planned.artistMbId()))
                    .findFirst()
                    .ifPresent(artist -> draft.addArtist = new LidarrOptionIds(artist.rootFolder().path(),
                            artist.qualityProfile().id(), artist.metadataProfile().id()));
        }
        if (planned.action() == PlanAction.ALREADY_COMPLETE) {
            draft.status = AlbumRequestStatus.COMPLETED;
            draft.step = AlbumRequestStep.DONE;
        } else if (planned.action() == PlanAction.ALREADY_DOWNLOADING) {
            draft.status = planned.queueStatus() == null ? AlbumRequestStatus.DOWNLOADING : planned.queueStatus();
            draft.message = planned.queueMessage();
            draft.seenInQueue = true;
            draft.step = AlbumRequestStep.DONE;
        } else if ((planned.artistUnmonitored() && approvedArtistId == null)
                || (planned.albumMonitoredIncomplete() && !approvedExisting)) {
            draft.status = AlbumRequestStatus.NEEDS_APPROVAL;
            draft.step = AlbumRequestStep.DONE;
            draft.message = APPROVAL_REQUIRED;
        }
        return draft.build();
    }

    static boolean isResumable(AlbumRequest request) {
        return request.step() != AlbumRequestStep.DONE && request.step() != AlbumRequestStep.SEARCHING;
    }

    static AlbumRequest recoverInterrupted(AlbumRequest request) {
        if (request.step() != AlbumRequestStep.SEARCHING || request.searchCommandId() != null) {
            return request;
        }
        return RequestDraft.change(request, draft -> {
            draft.step = AlbumRequestStep.DONE;
            draft.status = AlbumRequestStatus.SEARCH_UNKNOWN;
            draft.message = SEARCH_UNKNOWN;
        });
    }
}
