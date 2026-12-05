package org.hoohoot.bridge.adapter.out.musicbrainz;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.rest.client.reactive.QuarkusRestClientBuilder;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.Artist;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.ArtistSearch;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.EditionList;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.Recording;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.RecordingSearch;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.Release;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.ReleaseDetail;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.ReleaseGroup;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.ReleaseGroupSearch;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.Edition;
import org.hoohoot.bridge.domain.MusicBrainzClient;
import org.hoohoot.bridge.domain.MusicBrainzException;
import org.hoohoot.bridge.domain.MusicBrainzReference;
import org.hoohoot.bridge.domain.ReleaseTrack;

public class MusicBrainzApiClient implements MusicBrainzClient {

    private static final URI BASE = URI.create("https://musicbrainz.org/ws/2");
    private static final String APPLICATION = "PlaylistBridge/0.1.0";
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final int PAGE_SIZE = 100;
    private static final int RELEASE_GROUP_LIMIT = 25;
    private static final int MAX_PAGES = 5;
    private static final int MAX_RETRIES = 3;
    private static final long MAX_RETRY_WAIT_MS = 30000;
    private static final long DEFAULT_RETRY_WAIT_MS = 2000;
    private static final Pattern ISRC = Pattern.compile("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}");
    private static final Pattern RETRY_SECONDS = Pattern.compile("\\d+");
    private static final Pattern LUCENE_SPECIAL = Pattern.compile("[+\\-!(){}\\[\\]^\"~*?:\\\\/&|]");
    private static final ObjectMapper MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final String agent;
    private final MusicBrainzRateLimiter limiter;
    private final MusicBrainzApi api;

    public MusicBrainzApiClient(String contact, MusicBrainzRateLimiter limiter) {
        this(BASE, contact, limiter);
    }

    MusicBrainzApiClient(URI base, String contact, MusicBrainzRateLimiter limiter) {
        if (contact == null || contact.isBlank()) {
            throw new IllegalArgumentException("MUSICBRAINZ_CONTACT is required");
        }
        this.agent = APPLICATION + " ( " + contact.strip() + " )";
        this.limiter = limiter;
        this.api = QuarkusRestClientBuilder.newBuilder()
                .baseUri(base)
                .connectTimeout(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                .readTimeout(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)
                .followRedirects(true)
                .property("microprofile.rest.client.disable.default.mapper", true)
                .build(MusicBrainzApi.class);
    }

    @Override
    public List<AlbumCandidate> searchByIsrc(String isrc) {
        String code = isrc.replace("-", "").toUpperCase(Locale.ROOT);
        if (!ISRC.matcher(code).matches()) {
            return List.of();
        }
        List<AlbumCandidate> candidates = new ArrayList<>();
        for (int page = 0; page < MAX_PAGES; page++) {
            int offset = page * PAGE_SIZE;
            RecordingSearch data = recordingSearch("isrc:" + code, offset);
            List<Recording> recordings = data.recordings() == null ? List.of() : data.recordings();
            candidates.addAll(MusicBrainzMapping.fromRecordings(recordings));
            int count = data.count() == null ? 0 : data.count();
            if (recordings.size() < PAGE_SIZE || offset + recordings.size() >= count) {
                break;
            }
        }
        return candidates;
    }

    @Override
    public List<AlbumCandidate> searchRecordings(String artist, String title) {
        RecordingSearch data = recordingSearch(query("recording", title, artist), 0);
        return MusicBrainzMapping.fromRecordings(data.recordings() == null ? List.of() : data.recordings());
    }

    @Override
    public List<AlbumCandidate> searchReleaseGroups(String artist, String album) {
        String search = query("releasegroup", album, artist);
        ReleaseGroupSearch data = get(
                () -> api.releaseGroups(agent, MediaType.APPLICATION_JSON, search, RELEASE_GROUP_LIMIT, "json"),
                ReleaseGroupSearch.class);
        return MusicBrainzMapping.fromReleaseGroups(data.releaseGroups());
    }

    @Override
    public List<AlbumCandidate> getArtistReleaseGroups(String artist) {
        Optional<String> artistId = artistId(artist.strip());
        if (artistId.isEmpty()) {
            return List.of();
        }
        List<AlbumCandidate> candidates = new ArrayList<>();
        for (int page = 0; page < MAX_PAGES; page++) {
            int offset = page * PAGE_SIZE;
            ReleaseGroupSearch data = get(
                    () -> api.releaseGroupsOfArtist(agent, MediaType.APPLICATION_JSON, artistId.get(),
                            "artist-credits", PAGE_SIZE, offset, "json"),
                    ReleaseGroupSearch.class);
            List<ReleaseGroup> groups = data.releaseGroups() == null ? List.of() : data.releaseGroups();
            candidates.addAll(MusicBrainzMapping.fromReleaseGroups(groups));
            int count = data.count() == null ? 0 : data.count();
            if (groups.size() < PAGE_SIZE || offset + groups.size() >= count) {
                break;
            }
        }
        return candidates;
    }

    @Override
    public Optional<AlbumCandidate> getReleaseGroup(String releaseGroupId) {
        if (!MusicBrainzReference.isMbid(releaseGroupId)) {
            return Optional.empty();
        }
        return find(
                () -> api.releaseGroup(
                        agent, MediaType.APPLICATION_JSON, releaseGroupId, "artist-credits", "json"),
                ReleaseGroup.class)
                .flatMap(group -> MusicBrainzMapping.fromReleaseGroup(group, null));
    }

    @Override
    public Optional<AlbumCandidate> getReleaseGroupOfRelease(String releaseId) {
        if (!MusicBrainzReference.isMbid(releaseId)) {
            return Optional.empty();
        }
        return find(
                () -> api.release(
                        agent, MediaType.APPLICATION_JSON, releaseId, "release-groups+artist-credits", "json"),
                Release.class)
                .flatMap(release -> MusicBrainzMapping.fromReleaseGroup(release.releaseGroup(), release.artistCredit()));
    }

    private Optional<String> artistId(String artist) {
        if (artist.isEmpty() || MusicBrainzReference.isMbid(artist)) {
            return Optional.of(artist.toLowerCase(Locale.ROOT)).filter(id -> !id.isEmpty());
        }
        ArtistSearch data = get(
                () -> api.artists(agent, MediaType.APPLICATION_JSON, "artist:" + phrase(artist), 1, "json"),
                ArtistSearch.class);
        return Stream.ofNullable(data.artists())
                .flatMap(List::stream)
                .map(Artist::id)
                .filter(id -> id != null && !id.isEmpty())
                .findFirst();
    }

    @Override
    public List<Edition> getEditions(String releaseGroupId) {
        EditionList data = get(
                () -> api.releases(agent, MediaType.APPLICATION_JSON, releaseGroupId, "media", PAGE_SIZE, "json"),
                EditionList.class);
        return MusicBrainzMapping.editions(data.releases());
    }

    @Override
    public List<ReleaseTrack> getReleaseTracks(String editionId) {
        ReleaseDetail data = get(
                () -> api.release(
                        agent, MediaType.APPLICATION_JSON, editionId, "recordings+artist-credits+isrcs", "json"),
                ReleaseDetail.class);
        return MusicBrainzMapping.tracks(data);
    }

    private RecordingSearch recordingSearch(String search, int offset) {
        return get(
                () -> api.recordings(agent, MediaType.APPLICATION_JSON, search, PAGE_SIZE, offset, "json"),
                RecordingSearch.class);
    }

    private <T> T get(Supplier<Response> call, Class<T> type) {
        return find(call, type).orElseThrow(() -> failed(404));
    }

    private <T> Optional<T> find(Supplier<Response> call, Class<T> type) {
        for (int attempt = 0; ; attempt++) {
            limiter.acquire();
            long retryDelay;
            try (Response response = send(call)) {
                int status = response.getStatus();
                if ((status == 503 || status == 429) && attempt < MAX_RETRIES) {
                    retryDelay = retryDelay(response.getHeaderString("Retry-After"));
                } else if (status == 404) {
                    return Optional.empty();
                } else if (status < 200 || status >= 300) {
                    throw failed(status);
                } else {
                    return Optional.of(read(response, type));
                }
            }
            limiter.pause(retryDelay);
        }
    }

    private static Response send(Supplier<Response> call) {
        try {
            return call.get();
        } catch (RuntimeException e) {
            throw new MusicBrainzException("MusicBrainz API gave no answer");
        }
    }

    private static <T> T read(Response response, Class<T> type) {
        try {
            T value = MAPPER.readValue(response.readEntity(String.class), type);
            if (value != null) {
                return value;
            }
        } catch (JsonProcessingException | RuntimeException e) {
            throw unreadable();
        }
        throw unreadable();
    }

    private static MusicBrainzException failed(int status) {
        return new MusicBrainzException("MusicBrainz API error: " + status);
    }

    private static MusicBrainzException unreadable() {
        return new MusicBrainzException("MusicBrainz API gave an unreadable answer");
    }

    private static long retryDelay(String header) {
        String value = header == null ? "" : header.strip();
        if (!RETRY_SECONDS.matcher(value).matches()) {
            return DEFAULT_RETRY_WAIT_MS;
        }
        if (value.length() > 9) {
            return MAX_RETRY_WAIT_MS;
        }
        return Math.min(Long.parseLong(value) * 1000, MAX_RETRY_WAIT_MS);
    }

    private static String phrase(String value) {
        return "\"" + LUCENE_SPECIAL.matcher(value).replaceAll("\\\\$0") + "\"";
    }

    private static String query(String field, String value, String artist) {
        String main = field + ":" + phrase(value);
        return artist.isBlank() ? main : main + " AND artist:" + phrase(artist);
    }
}
