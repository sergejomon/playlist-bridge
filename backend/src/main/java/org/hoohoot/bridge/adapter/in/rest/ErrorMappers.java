package org.hoohoot.bridge.adapter.in.rest;

import io.quarkus.logging.Log;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.Objects;
import org.hoohoot.bridge.application.BridgeException;
import org.hoohoot.bridge.application.PlanConflictException;
import org.hoohoot.bridge.application.SyncConflictException;
import org.hoohoot.bridge.domain.ConfirmSummary;
import org.hoohoot.bridge.domain.SpotifyException;
import org.hoohoot.bridge.domain.SyncPreview;
import org.jboss.resteasy.reactive.server.ServerExceptionMapper;

public class ErrorMappers {

    public record Failure(String error) {
    }

    public record PlanFailure(String error, ConfirmSummary summary) {
    }

    public record SyncFailure(String error, SyncPreview preview) {
    }

    @ServerExceptionMapper
    public Response planConflict(PlanConflictException error) {
        return json(error.status(), new PlanFailure(error.getMessage(), error.summary()));
    }

    @ServerExceptionMapper
    public Response syncConflict(SyncConflictException error) {
        return json(error.status(), new SyncFailure(error.getMessage(), error.preview()));
    }

    @ServerExceptionMapper
    public Response refused(BridgeException error) {
        return json(error.status(), new Failure(error.getMessage()));
    }

    @ServerExceptionMapper
    public Response spotify(SpotifyException error) {
        return json(error.status() == 401 ? 409 : 500, new Failure(error.getMessage()));
    }

    @ServerExceptionMapper
    public Response web(WebApplicationException error) {
        return error.getResponse();
    }

    @ServerExceptionMapper
    public Response unexpected(RuntimeException error) {
        Log.warn("A request failed", error);
        return json(500, new Failure(Objects.requireNonNullElse(error.getMessage(), "Unknown error")));
    }

    static Response json(int status, Object body) {
        return Response.status(status).type(MediaType.APPLICATION_JSON_TYPE).entity(body).build();
    }
}
