package org.hoohoot.bridge.adapter.in.rest;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.inject.Inject;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import java.util.Optional;
import org.hoohoot.bridge.domain.SyncApprovals;
import org.hoohoot.bridge.domain.SyncPreview;
import org.hoohoot.bridge.domain.SyncResult;

@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class SyncResource {

    private static final List<String> APPROVALS = List.of("recreate", "shrink", "removeManual", "createAnyway");

    @Inject
    CurrentUser user;

    @POST
    @Path("/sync-preview")
    public SyncPreview preview() {
        return user.bridge().previewSync(user.address());
    }

    @POST
    @Path("/sync")
    public SyncResult sync(@HeaderParam("Content-Type") String type, byte[] raw) {
        JsonNode body = Body.read(type, raw);
        Optional<String> previewId = Body.filled(body, "previewId");
        Optional<SyncApprovals> approvals = readApprovals(body.path("approvals"));
        if (previewId.isEmpty() || approvals.isEmpty()) {
            throw Body.refuse("previewId must be a string and approvals must hold true or false values");
        }
        return user.bridge().sync(user.address(), previewId.get(), approvals.get());
    }

    private static Optional<SyncApprovals> readApprovals(JsonNode value) {
        if (!(value.isMissingNode() || value.isObject())) {
            return Optional.empty();
        }
        if (APPROVALS.stream().map(value::path).anyMatch(given -> !(given.isMissingNode() || given.isBoolean()))) {
            return Optional.empty();
        }
        return Optional.of(new SyncApprovals(given(value, "recreate"), given(value, "shrink"),
                given(value, "removeManual"), given(value, "createAnyway")));
    }

    private static Boolean given(JsonNode value, String name) {
        JsonNode flag = value.path(name);
        return flag.isBoolean() ? flag.booleanValue() : null;
    }
}
