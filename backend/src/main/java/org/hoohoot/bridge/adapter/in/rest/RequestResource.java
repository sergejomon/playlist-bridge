package org.hoohoot.bridge.adapter.in.rest;

import com.fasterxml.jackson.databind.JsonNode;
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
import org.hoohoot.bridge.application.BridgeService;
import org.hoohoot.bridge.domain.AlbumRequest;
import org.hoohoot.bridge.domain.Approvals;
import org.hoohoot.bridge.domain.ConfirmSummary;
import org.hoohoot.bridge.domain.LidarrCheck;
import org.hoohoot.bridge.domain.LidarrOptions;

@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class RequestResource {

    public record Accepted(List<AlbumRequest> requests) {
    }

    public record Rematched(int added) {
    }

    @Inject
    CurrentUser user;

    @GET
    @Path("/lidarr/options")
    public LidarrOptions options() {
        return user.bridge().getLidarrOptions();
    }

    @POST
    @Path("/lidarr/options")
    public Ok choose(@HeaderParam("Content-Type") String type, byte[] raw) {
        JsonNode body = Body.read(type, raw);
        JsonNode rootFolder = body.path("rootFolderId");
        JsonNode quality = body.path("qualityProfileId");
        JsonNode metadata = body.path("metadataProfileId");
        if (!Body.isInteger(rootFolder) || !Body.isInteger(quality) || !Body.isInteger(metadata)) {
            throw Body.refuse("rootFolderId, qualityProfileId and metadataProfileId must be integers");
        }
        user.bridge().setLidarrOptions(user.address(), rootFolder.intValue(), quality.intValue(),
                metadata.intValue());
        return Ok.DONE;
    }

    @GET
    @Path("/confirm-summary")
    public ConfirmSummary summary() {
        return user.bridge().buildConfirmSummary(user.address());
    }

    @POST
    @Path("/confirm")
    public Response confirm(@HeaderParam("Content-Type") String type, byte[] raw) {
        JsonNode body = Body.read(type, raw);
        Optional<String> planId = Body.filled(body, "planId");
        Optional<Approvals> approvals = readApprovals(body.path("approvals"));
        if (planId.isEmpty() || approvals.isEmpty()) {
            throw Body.refuse("planId must be a string and approvals must list artist IDs and release group IDs");
        }
        return accepted(user.bridge().confirm(user.address(), planId.get(), approvals.get()));
    }

    @POST
    @Path("/resume")
    public Response resume() {
        return accepted(user.bridge().resume(user.address()));
    }

    @POST
    @Path("/retry-search")
    public Response retry(@HeaderParam("Content-Type") String type, byte[] raw) {
        String id = Body.filled(Body.read(type, raw), "musicbrainzId")
                .orElseThrow(() -> Body.refuse("musicbrainzId must be a non-empty string"));
        return accepted(user.bridge().retrySearch(user.address(), id));
    }

    @GET
    @Path("/request-status")
    public List<AlbumRequest> requestStatus() {
        return user.bridge().pollAlbumStatus(user.address());
    }

    @POST
    @Path("/check-lidarr")
    public List<LidarrCheck> checkLidarr() {
        return user.bridge().checkLidarr(user.address());
    }

    @POST
    @Path("/rematch")
    public Rematched rematch() {
        BridgeService bridge = user.bridge();
        return new Rematched(bridge.rematchMissing(user.address()));
    }

    private static Response accepted(List<AlbumRequest> requests) {
        return Response.status(202).entity(new Accepted(requests)).build();
    }

    private static Optional<Approvals> readApprovals(JsonNode value) {
        if (value.isMissingNode()) {
            return Optional.of(new Approvals(List.of(), List.of()));
        }
        if (!value.isObject()) {
            return Optional.empty();
        }
        Optional<List<Integer>> artists = Body.list(value.path("unmonitoredArtists"), Body::isInteger,
                JsonNode::intValue);
        Optional<List<String>> albums = Body.list(value.path("existingAlbums"), JsonNode::isTextual,
                JsonNode::textValue);
        return artists.flatMap(ids -> albums.map(releases -> new Approvals(ids, releases)));
    }
}
