package org.hoohoot.bridge.adapter.in.rest;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.NullNode;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.hoohoot.bridge.application.BridgeService;
import org.hoohoot.bridge.application.PlaylistAddress;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.BridgeOverview;
import org.hoohoot.bridge.domain.LidarrOptionIds;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.SpotifyException;
import org.hoohoot.bridge.domain.SpotifyPlaylist;
import org.hoohoot.bridge.domain.TrackMatch;

@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class PlaylistResource {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Imported(List<TrackMatch> tracks, List<AlbumGroup> albumGroups, Integer skippedCount) {
    }

    public record SelectedOptions(int rootFolderId, int qualityProfileId, int metadataProfileId) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Session(
            String playlistId,
            boolean awaitingNavidrome,
            String playlistName,
            SelectedOptions lidarrOptions,
            Integer skippedCount,
            List<TrackMatch> matches,
            List<AlbumGroup> albumGroups,
            List<AlbumRequest> requestedAlbums,
            String confirmedAt,
            boolean requesting,
            boolean syncing,
            String busyPlaylist,
            String requestError,
            String navidromePlaylistId) {
    }

    @Inject
    CurrentUser user;

    @GET
    @Path("/playlists")
    public List<SpotifyPlaylist> playlists() {
        return user.bridge().listPlaylists();
    }

    @POST
    @Path("/import")
    public Response importPlaylist(@HeaderParam("Content-Type") String type, byte[] raw) {
        BridgeService bridge = user.bridge();
        JsonNode body = Body.read(type, raw);
        Optional<String> id = Body.filled(body, "playlistId");
        Optional<String> name = Body.filled(body, "playlistName");
        if (id.isEmpty() || name.isEmpty()) {
            throw Body.refuse("Missing playlistId or playlistName");
        }
        try {
            PlaylistSession session = bridge.importAndMatch(id.get(), name.get(), user.tokenId().isEmpty());
            return Response.ok(new Imported(session.matches(), session.albumGroups(), session.skippedCount())).build();
        } catch (SpotifyException e) {
            if (e.status() == 403 || e.status() == 404) {
                return ErrorMappers.json(e.status(), new ErrorMappers.Failure(e.getMessage()));
            }
            throw e;
        }
    }

    @GET
    @Path("/session")
    public Object session() {
        BridgeService bridge = user.bridge();
        PlaylistAddress at = user.address();
        Optional<PlaylistSession> found = bridge.getSession(at);
        if (found.isEmpty()) {
            return NullNode.getInstance();
        }
        PlaylistSession session = found.get();
        boolean busy = bridge.isBusy(at);
        SelectedOptions options = session.lidarrRootFolderId() != null
                && session.lidarrQualityProfileId() != null
                && session.lidarrMetadataProfileId() != null
                        ? new SelectedOptions(session.lidarrRootFolderId(), session.lidarrQualityProfileId(),
                                session.lidarrMetadataProfileId())
                        : null;
        return new Session(
                session.spotifyPlaylistId(),
                bridge.isAwaitingNavidrome(at),
                session.spotifyPlaylistName(),
                options,
                session.skippedCount(),
                session.matches(),
                session.albumGroups(),
                session.albumRequests(),
                session.confirmedAt(),
                busy && !bridge.isSyncing(),
                busy && bridge.isSyncing(),
                busy ? null : bridge.busyPlaylist().orElse(null),
                bridge.getRunError(at).orElse(null),
                bridge.getPlaylistId(at).orElse(null));
    }

    @GET
    @Path("/bridges")
    public List<BridgeOverview> bridges() {
        return user.bridge().overview();
    }

    @POST
    @Path("/bridges/refresh")
    public List<BridgeOverview> refresh() {
        BridgeService bridge = user.bridge();
        bridge.pollAllStatuses();
        return bridge.overview();
    }

    @POST
    @Path("/bridges/open")
    public List<BridgeOverview> open(@HeaderParam("Content-Type") String type, byte[] raw) {
        return change(Body.read(type, raw), user.bridge()::openSession);
    }

    @POST
    @Path("/bridges/remove")
    public List<BridgeOverview> remove(@HeaderParam("Content-Type") String type, byte[] raw) {
        return change(Body.read(type, raw), user.bridge()::removeSession);
    }

    private List<BridgeOverview> change(JsonNode body, Consumer<String> action) {
        String id = Body.filled(body, "playlistId")
                .orElseThrow(() -> Body.refuse("playlistId must be a non-empty string"));
        action.accept(id);
        return user.bridge().overview();
    }
}
