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
import org.hoohoot.bridge.adapter.config.BridgeSettings;
import org.hoohoot.bridge.application.BridgeService;
import org.hoohoot.bridge.domain.AlbumGroup;
import org.hoohoot.bridge.domain.LidarrPage;
import org.hoohoot.bridge.domain.PlaylistSession;
import org.hoohoot.bridge.domain.SearchMode;
import org.hoohoot.bridge.domain.SearchRequest;
import org.hoohoot.bridge.domain.TrackList;
import org.hoohoot.bridge.domain.TrackMatch;

@Path("/")
@Produces(MediaType.APPLICATION_JSON)
public class AlbumResource {

    private static final int MAX_SEARCH_TEXT = 300;
    private static final String NO_GROUP = "groupId must be a non-empty string";

    public record Decided(List<TrackMatch> matches, List<AlbumGroup> albumGroups) {
    }

    @Inject
    CurrentUser user;

    @Inject
    BridgeSettings settings;

    @POST
    @Path("/search-albums")
    public AlbumGroup search(@HeaderParam("Content-Type") String type, byte[] raw) {
        BridgeService bridge = user.bridge();
        JsonNode body = Body.read(type, raw);
        String groupId = groupId(body);
        SearchRequest search = readSearch(body)
                .orElseThrow(() -> Body.refuse("The search is not valid. Fill in the song or album name."));
        return bridge.searchAlbumCandidates(user.address(), groupId, search);
    }

    @POST
    @Path("/track-list")
    public TrackList trackList(@HeaderParam("Content-Type") String type, byte[] raw) {
        JsonNode body = Body.read(type, raw);
        Optional<String> groupId = Body.filled(body, "groupId");
        Optional<String> musicbrainzId = Body.filled(body, "musicbrainzId");
        JsonNode edition = body.path("editionId");
        if (groupId.isEmpty() || musicbrainzId.isEmpty() || !(edition.isMissingNode() || edition.isTextual())) {
            throw Body.refuse("groupId and musicbrainzId must be non-empty strings");
        }
        return user.bridge().loadTrackList(user.address(), groupId.get(), musicbrainzId.get(), edition.textValue());
    }

    @POST
    @Path("/lidarr-page")
    public LidarrPage lidarrPage(@HeaderParam("Content-Type") String type, byte[] raw) {
        BridgeService bridge = user.bridge();
        JsonNode body = Body.read(type, raw);
        String groupId = groupId(body);
        JsonNode release = body.path("musicbrainzId");
        if (!(release.isMissingNode() || release.isTextual() && !release.textValue().isEmpty())) {
            throw Body.refuse("musicbrainzId must be a non-empty string");
        }
        return bridge.lidarrPage(user.address(), groupId, release.textValue(), settings.lidarrPublicUrl());
    }

    @POST
    @Path("/select-album")
    public AlbumGroup select(@HeaderParam("Content-Type") String type, byte[] raw) {
        BridgeService bridge = user.bridge();
        JsonNode body = Body.read(type, raw);
        String groupId = groupId(body);
        JsonNode choice = body.path("musicbrainzId");
        if (!(choice.isNull() || choice.isTextual())) {
            throw Body.refuse("musicbrainzId must be a string or null");
        }
        return bridge.selectCandidate(user.address(), groupId, choice.textValue());
    }

    @POST
    @Path("/skip-album")
    public AlbumGroup skip(@HeaderParam("Content-Type") String type, byte[] raw) {
        BridgeService bridge = user.bridge();
        JsonNode body = Body.read(type, raw);
        String groupId = groupId(body);
        JsonNode skipped = body.path("skipped");
        if (!skipped.isBoolean()) {
            throw Body.refuse("skipped must be a boolean");
        }
        return bridge.skipAlbumGroup(user.address(), groupId, skipped.booleanValue());
    }

    @POST
    @Path("/match-decision")
    public Decided decide(@HeaderParam("Content-Type") String type, byte[] raw) {
        BridgeService bridge = user.bridge();
        JsonNode body = Body.read(type, raw);
        JsonNode position = body.path("position");
        if (!Body.isInteger(position) || position.intValue() < 0) {
            throw Body.refuse("position must be a non-negative integer");
        }
        JsonNode accepted = body.path("accepted");
        if (!accepted.isBoolean()) {
            throw Body.refuse("accepted must be a boolean");
        }
        bridge.acceptDoubtfulMatch(user.address(), position.intValue(), accepted.booleanValue());
        PlaylistSession session = bridge.getSession(user.address()).orElseThrow();
        return new Decided(session.matches(), session.albumGroups());
    }

    private static String groupId(JsonNode body) {
        return Body.filled(body, "groupId").orElseThrow(() -> Body.refuse(NO_GROUP));
    }

    private static Optional<SearchRequest> readSearch(JsonNode body) {
        JsonNode given = body.path("mode");
        Optional<SearchMode> mode = given.isMissingNode()
                ? Optional.of(SearchMode.AUTO)
                : switch (given.isTextual() ? given.textValue() : "") {
                    case "auto" -> Optional.of(SearchMode.AUTO);
                    case "song" -> Optional.of(SearchMode.SONG);
                    case "album" -> Optional.of(SearchMode.ALBUM);
                    case "artist" -> Optional.of(SearchMode.ARTIST);
                    case "mbid" -> Optional.of(SearchMode.MBID);
                    default -> Optional.empty();
                };
        if (mode.isEmpty()
                || !isSearchText(body, "trackId", false)
                || !isSearchText(body, "artist", true)
                || !isSearchText(body, "title", false)
                || !isSearchText(body, "album", false)) {
            return Optional.empty();
        }
        return Optional.of(new SearchRequest(mode.get(), stripped(body, "trackId"), stripped(body, "artist"),
                stripped(body, "title"), stripped(body, "album"), reference(mode.get(), body)));
    }

    private static String reference(SearchMode mode, JsonNode body) {
        return mode == SearchMode.MBID && isSearchText(body, "mbid", false) ? stripped(body, "mbid") : null;
    }

    private static boolean isSearchText(JsonNode body, String name, boolean mayBeBlank) {
        JsonNode value = body.path(name);
        return value.isMissingNode() || value.isTextual()
                && value.textValue().length() <= MAX_SEARCH_TEXT
                && (mayBeBlank || !value.textValue().isBlank());
    }

    private static String stripped(JsonNode body, String name) {
        return Body.text(body, name).map(String::strip).orElse(null);
    }
}
