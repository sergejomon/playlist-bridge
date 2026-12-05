package org.hoohoot.bridge.adapter.in.rest;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.inject.Inject;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.List;
import org.hoohoot.bridge.application.BridgeException;
import org.hoohoot.bridge.application.Tokens;

@Path("/tokens")
@Produces(MediaType.APPLICATION_JSON)
public class TokenResource {

    private static final int MAX_NAME = 60;
    private static final String BAD_NAME = "name must be 1 to 60 characters";

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Entry(String id, String name, String createdAt, String lastUsedAt) {
    }

    @Inject
    CurrentUser user;

    @Inject
    Tokens tokens;

    @GET
    @BrowserOnly
    public List<Entry> list() {
        return tokens.list(user.uid()).stream()
                .map(token -> new Entry(token.id(), token.name(), token.createdAt(), token.lastUsedAt()))
                .toList();
    }

    @POST
    @BrowserOnly
    public Response create(@HeaderParam("Content-Type") String type, byte[] raw) {
        JsonNode body = Body.read(type, raw);
        String name = Body.text(body, "name")
                .map(String::strip)
                .filter(TokenResource::isName)
                .orElseThrow(() -> Body.refuse(BAD_NAME));
        return Response.ok(tokens.create(user.user(), name)).header("Cache-Control", "no-store").build();
    }

    @DELETE
    @Path("/current")
    public Ok revokeCurrent() {
        return revoked(user.tokenId().orElse(null));
    }

    @DELETE
    @Path("/{id}")
    @BrowserOnly
    public Ok revoke(@PathParam("id") String id) {
        return revoked(id);
    }

    private Ok revoked(String id) {
        if (id == null || !tokens.revoke(user.uid(), id)) {
            throw new BridgeException("Unknown token", 404);
        }
        return Ok.DONE;
    }

    private static boolean isName(String name) {
        int length = name.codePointCount(0, name.length());
        return length >= 1 && length <= MAX_NAME && name.codePoints().noneMatch(Character::isISOControl);
    }
}
