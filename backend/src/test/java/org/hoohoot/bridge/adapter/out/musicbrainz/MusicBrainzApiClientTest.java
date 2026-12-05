package org.hoohoot.bridge.adapter.out.musicbrainz;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.quarkus.test.junit.QuarkusTest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.hoohoot.bridge.adapter.out.FakeHttpServer;
import org.hoohoot.bridge.adapter.out.FakeHttpServer.Reply;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.Edition;
import org.hoohoot.bridge.domain.MusicBrainzException;
import org.hoohoot.bridge.domain.ReleaseTrack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

@QuarkusTest
class MusicBrainzApiClientTest {

    private static final String CONTACT = "admin@example.invalid";
    private static final String NO_RECORDINGS = "{\"count\":0,\"recordings\":[]}";
    private static final String QUEEN =
            "\"artist-credit\":[{\"name\":\"Queen\",\"artist\":{\"id\":\"artist-1\",\"name\":\"Queen\"}}]";

    private final AtomicLong now = new AtomicLong();
    private final List<Long> waits = new CopyOnWriteArrayList<>();
    private FakeHttpServer server;

    @BeforeEach
    void start() {
        server = new FakeHttpServer();
        server.answer(request -> Reply.ok(NO_RECORDINGS));
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private MusicBrainzRateLimiter limiter() {
        return new MusicBrainzRateLimiter(now::get, ms -> {
            waits.add(ms);
            now.addAndGet(ms);
        });
    }

    private MusicBrainzApiClient client(MusicBrainzRateLimiter limiter) {
        return new MusicBrainzApiClient(URI.create(server.url() + "/ws/2"), CONTACT, limiter);
    }

    private MusicBrainzApiClient client() {
        return client(limiter());
    }

    private List<Long> requestTimes() {
        List<Long> times = new CopyOnWriteArrayList<>();
        server.answer(request -> {
            times.add(now.get());
            return Reply.ok(NO_RECORDINGS);
        });
        return times;
    }

    private static String releaseGroup(String id, String extra) {
        return "{\"id\":\"" + id + "\",\"title\":\"Title " + id + "\",\"primary-type\":\"Album\""
                + (extra.isEmpty() ? "" : "," + extra) + "}";
    }

    private static String releaseGroups(String... groups) {
        return "{\"release-groups\":[" + String.join(",", groups) + "]}";
    }

    private static String oneRecording(String releases) {
        return "{\"count\":1,\"recordings\":[{\"id\":\"rec\",\"releases\":[" + releases + "]}]}";
    }

    private static String official(String group) {
        return "{\"status\":\"Official\",\"release-group\":" + group + "}";
    }

    @Test
    void identifiesTheAppWithTheContact() {
        client().searchByIsrc("GBUM71029604");

        assertEquals("PlaylistBridge/0.1.0 ( " + CONTACT + " )", server.last().header("User-Agent"));
        assertEquals("application/json", server.last().header("Accept"));
        assertEquals("/ws/2/recording", server.last().path());
    }

    @Test
    void refusesToStartWithoutAContact() {
        assertThrows(IllegalArgumentException.class, () -> new MusicBrainzApiClient(" ", limiter()));
    }

    @Test
    void waits1100MillisecondsBetweenSimultaneousCalls() {
        MusicBrainzRateLimiter frozen = new MusicBrainzRateLimiter(now::get, waits::add);
        MusicBrainzApiClient client = client(frozen);

        List<CompletableFuture<List<AlbumCandidate>>> calls = List.of("GBUM71029604", "USAT20701447", "GBAYE0200774")
                .stream()
                .map(isrc -> CompletableFuture.supplyAsync(() -> client.searchByIsrc(isrc)))
                .toList();
        calls.forEach(CompletableFuture::join);

        assertEquals(List.of(1100L, 2200L), waits.stream().sorted().toList());
        assertEquals(3, server.requests().size());
    }

    @Test
    void keepsTheSpacingForCallsMadeOneAfterAnother() {
        List<Long> times = requestTimes();
        MusicBrainzApiClient client = client();

        client.searchByIsrc("GBUM71029604");
        client.searchByIsrc("USAT20701447");

        assertEquals(List.of(0L, 1100L), times);
    }

    @Test
    void sharesTheSpacingBetweenClientsOfOneLimiter() {
        List<Long> times = requestTimes();
        MusicBrainzRateLimiter shared = limiter();

        client(shared).searchByIsrc("GBUM71029604");
        client(shared).searchByIsrc("USAT20701447");

        assertEquals(List.of(0L, 1100L), times);
    }

    @Test
    void retries503OnceAfterRetryAfterSeconds() {
        server.answerInTurn(Reply.status(503, Map.of("Retry-After", "5")), Reply.ok(NO_RECORDINGS));

        client().searchByIsrc("GBUM71029604");

        assertEquals(2, server.requests().size());
        assertTrue(waits.contains(5000L));
    }

    @ParameterizedTest
    @ValueSource(strings = {"600", "99999999999999999999"})
    void capsRetryAfterAt30Seconds(String seconds) {
        server.answerInTurn(Reply.status(429, Map.of("Retry-After", seconds)), Reply.ok(NO_RECORDINGS));

        client().searchByIsrc("GBUM71029604");

        assertEquals(List.of(30000L), waits);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"soon", "-4"})
    void waits2SecondsWhenRetryAfterIsNotUsable(String value) {
        Map<String, String> headers = value == null ? Map.of() : Map.of("Retry-After", value);
        server.answerInTurn(Reply.status(503, headers), Reply.ok(NO_RECORDINGS));

        client().searchByIsrc("GBUM71029604");

        assertTrue(waits.contains(2000L));
    }

    @Test
    void stopsAfter3RetriesAndReportsTheStatus() {
        server.answer(request -> Reply.status(503));

        MusicBrainzException error =
                assertThrows(MusicBrainzException.class, () -> client().searchByIsrc("GBUM71029604"));

        assertEquals("MusicBrainz API error: 503", error.getMessage());
        assertEquals(4, server.requests().size());
    }

    @Test
    void doesNotRetryOtherErrors() {
        server.answer(request -> Reply.status(400));

        MusicBrainzException error =
                assertThrows(MusicBrainzException.class, () -> client().searchByIsrc("GBUM71029604"));

        assertEquals("MusicBrainz API error: 400", error.getMessage());
        assertEquals(1, server.requests().size());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"<html>no</html>"})
    void reportsAnAnswerItCannotUse(String body) {
        server.answer(request -> body == null ? null : Reply.ok(body));

        assertThrows(MusicBrainzException.class, () -> client().searchByIsrc("GBUM71029604"));
    }

    @Test
    void escapesLuceneSpecialCharacters() {
        client().searchRecordings("AC/DC", "Rock \"n\" Roll (Live) [2011]: a+b && c | d");

        assertEquals(
                "recording:\"Rock \\\"n\\\" Roll \\(Live\\) \\[2011\\]\\: a\\+b \\&\\& c \\| d\" AND artist:\"AC\\/DC\"",
                server.last().query("query"));
        assertEquals("json", server.last().query("fmt"));
        assertEquals("100", server.last().query("limit"));
    }

    @Test
    void escapesLuceneSpecialCharactersInReleaseGroupSearches() {
        client().searchReleaseGroups("Sigur R\u00f3s", "\u00c1g\u00e6tis byrjun? ~ *");

        assertEquals(
                "releasegroup:\"\u00c1g\u00e6tis byrjun\\? \\~ \\*\" AND artist:\"Sigur R\u00f3s\"",
                server.last().query("query"));
        assertEquals("25", server.last().query("limit"));
    }

    @Test
    void sendsBracesAndPercentSignsAsTheyAre() {
        client().searchReleaseGroups("{artist}", "100% %41 #1");

        assertEquals("releasegroup:\"100% %41 #1\" AND artist:\"\\{artist\\}\"", server.last().query("query"));
    }

    @Test
    void ignoresCaseAndHyphensInAValidIsrc() {
        client().searchByIsrc("gb-um7-10-29604");

        assertEquals("isrc:GBUM71029604", server.last().query("query"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "GB", "GBUM7102960", "GBUM710296045", "1234567890AB", "GBUM71029604 ", "GB\\UM71029604"})
    void returnsNothingAndMakesNoRequestForAnInvalidIsrc(String isrc) {
        assertEquals(List.of(), client().searchByIsrc(isrc));
        assertTrue(server.requests().isEmpty());
    }

    private static Reply page(int count, int size) {
        String recordings = IntStream.range(0, size)
                .mapToObj(i -> "{\"releases\":[" + official(releaseGroup("rg-" + i, "")) + "]}")
                .collect(Collectors.joining(","));
        return Reply.ok("{\"count\":" + count + ",\"recordings\":[" + recordings + "]}");
    }

    @Test
    void readsPagesOf100UntilEveryRecordingIsRead() {
        server.answerInTurn(page(250, 100), page(250, 100), page(250, 50));

        List<AlbumCandidate> results = client().searchByIsrc("GBUM71029604");

        assertEquals(List.of("0", "100", "200"), server.requests().stream().map(r -> r.query("offset")).toList());
        assertEquals(List.of("100", "100", "100"), server.requests().stream().map(r -> r.query("limit")).toList());
        assertEquals(250, results.size());
    }

    @Test
    void readsAtMost5Pages() {
        Reply full = page(1000, 100);
        server.answer(request -> full);

        client().searchByIsrc("GBUM71029604");

        assertEquals(5, server.requests().size());
    }

    @Test
    void usesOnlyOfficialReleasesAndKeepsAMissingStatus() {
        server.answer(request -> Reply.ok(oneRecording(String.join(",",
                official(releaseGroup("rg-official", "")),
                "{\"release-group\":" + releaseGroup("rg-no-status", "") + "}",
                "{\"status\":\"Bootleg\",\"release-group\":" + releaseGroup("rg-bootleg", "") + "}",
                "{\"status\":\"Promotion\",\"release-group\":" + releaseGroup("rg-promo", "") + "}"))));

        List<AlbumCandidate> results = client().searchByIsrc("GBUM71029604");

        assertEquals(List.of("rg-official", "rg-no-status"),
                results.stream().map(AlbumCandidate::musicbrainzId).toList());
    }

    @Test
    void mapsReleaseGroupFieldsAndStartsWithNoMatchedTracks() {
        server.answer(request -> Reply.ok(oneRecording(official("{\"id\":\"rg-1\",\"title\":\"Live Thing\","
                + "\"primary-type\":\"Album\",\"secondary-types\":[\"Live\"],"
                + "\"first-release-date\":\"1984-05-01\"," + QUEEN + "}"))));

        AlbumCandidate candidate = client().searchByIsrc("GBUM71029604").getFirst();

        assertEquals(
                new AlbumCandidate("rg-1", "Live Thing", "Queen", "artist-1", 1984, "Album", List.of("Live"),
                        null, List.of(), null),
                candidate);
    }

    @Test
    void makesOneRequestOfAtMost100Recordings() {
        server.answer(request -> Reply.ok("{\"count\":500,\"recordings\":[]}"));

        client().searchRecordings("Queen", "Bohemian Rhapsody");

        assertEquals(1, server.requests().size());
        assertEquals("recording:\"Bohemian Rhapsody\" AND artist:\"Queen\"", server.last().query("query"));
        assertEquals("100", server.last().query("limit"));
        assertEquals("0", server.last().query("offset"));
    }

    @Test
    void setsTheArtistMbidForASingleCreditedArtist() {
        server.answer(request -> Reply.ok(releaseGroups(releaseGroup("rg-1", QUEEN))));

        AlbumCandidate candidate = client().searchReleaseGroups("Queen", "Album").getFirst();

        assertEquals("Queen", candidate.artist());
        assertEquals("artist-1", candidate.artistMbId());
    }

    @Test
    void leavesTheArtistMbidEmptyForSeveralCreditedArtists() {
        server.answer(request -> Reply.ok(releaseGroups(releaseGroup("rg-1",
                "\"artist-credit\":[{\"name\":\"Queen\",\"joinphrase\":\" & \",\"artist\":{\"id\":\"artist-1\"}},"
                        + "{\"name\":\"David Bowie\",\"artist\":{\"id\":\"artist-2\"}}]"))));

        AlbumCandidate candidate = client().searchReleaseGroups("Queen", "Album").getFirst();

        assertEquals("Queen & David Bowie", candidate.artist());
        assertNull(candidate.artistMbId());
    }

    @Test
    void takesTheArtistFromTheReleaseWhenTheReleaseGroupHasNoCredit() {
        server.answer(request -> Reply.ok(oneRecording(
                "{\"status\":\"Official\"," + QUEEN + ",\"release-group\":" + releaseGroup("rg-1", "") + "}")));

        AlbumCandidate candidate = client().searchByIsrc("GBUM71029604").getFirst();

        assertEquals("Queen", candidate.artist());
        assertEquals("artist-1", candidate.artistMbId());
    }

    @Test
    void usesTheCreditOfTheRecordingWhenTheReleaseHasNone() {
        server.answer(request -> Reply.ok("{\"count\":1,\"recordings\":[{" + QUEEN + ",\"releases\":["
                + official(releaseGroup("rg-1", "")) + "]}]}"));

        AlbumCandidate candidate = client().searchByIsrc("GBUM71029604").getFirst();

        assertEquals("Queen", candidate.artist());
        assertEquals("artist-1", candidate.artistMbId());
    }

    @Test
    void neverSetsAnArtistMbidForAVariousArtistsAlbum() {
        server.answer(request -> Reply.ok(releaseGroups(
                releaseGroup("rg-va", "\"artist-credit\":[{\"name\":\"Various Artists\","
                        + "\"artist\":{\"id\":\"89ad4ac3-39f7-470e-963a-56509c546377\"}}]"),
                releaseGroup("rg-va-name", "\"artist-credit\":[{\"name\":\"Various Artists\","
                        + "\"artist\":{\"id\":\"other-id\"}}]"))));

        List<AlbumCandidate> results = client().searchReleaseGroups("Queen", "Album");

        assertEquals("Various Artists", results.getFirst().artist());
        assertNull(results.getFirst().artistMbId());
        assertNull(results.get(1).artistMbId());
    }

    @Test
    void readsTheYearFromTheFirstReleaseDate() {
        server.answer(request -> Reply.ok(releaseGroups(
                releaseGroup("rg-1", "\"first-release-date\":\"\""),
                releaseGroup("rg-2", "\"first-release-date\":\"2011\""))));

        List<AlbumCandidate> results = client().searchReleaseGroups("Queen", "Album");

        assertNull(results.getFirst().year());
        assertEquals(2011, results.get(1).year());
    }

    @Test
    void listsOfficialVersionsFirstOldestFirst() {
        server.answer(request -> Reply.ok("""
                {"releases":[
                {"id":"boot","status":"Bootleg","date":"1960"},
                {"id":"new","status":"Official","date":"2004"},
                {"id":"old","status":"Official","date":"1975",
                 "media":[{"format":"CD","track-count":10},{"format":"CD","track-count":12}]}]}"""));

        List<Edition> editions = client().getEditions("rg-1");

        assertEquals(List.of("old", "new", "boot"), editions.stream().map(Edition::id).toList());
        assertEquals("CD", editions.getFirst().format());
        assertEquals(22, editions.getFirst().trackCount());
        assertTrue(editions.getFirst().official());
        assertEquals("rg-1", server.last().query("release-group"));
        assertEquals("media", server.last().query("inc"));
    }

    @Test
    void readsEveryDiscWithCodesLengthsAndArtists() {
        server.answer(request -> Reply.ok("""
                {"media":[
                {"position":1,"tracks":[{"number":"A1","title":"One","length":1000,
                 "recording":{"isrcs":["X"],"artist-credit":[{"name":"Anne"}]}}]},
                {"position":2,"tracks":[{"number":"1","title":"Two","length":null,
                 "artist-credit":[{"name":"Anne"}],"recording":{}}]}]}"""));

        List<ReleaseTrack> tracks = client().getReleaseTracks("e1");

        assertEquals(
                new ArrayList<>(List.of(
                        new ReleaseTrack(1, "A1", "One", "Anne", 1000, List.of("X")),
                        new ReleaseTrack(2, "1", "Two", "Anne", null, List.of()))),
                tracks);
        assertEquals("/ws/2/release/e1", server.last().path());
        assertEquals("recordings+artist-credits+isrcs", server.last().query("inc"));
    }

    @Test
    void keepsAnEditionIdInsideOnePathSegment() {
        server.answer(request -> Reply.ok("{}"));

        client().getReleaseTracks("a/b?c");

        assertEquals("/ws/2/release/a%2Fb%3Fc", server.last().path());
    }

    @Test
    void leavesTheArtistOutOfTheSearchWhenItIsEmpty() {
        server.answer(request -> Reply.ok(releaseGroups()));

        client().searchReleaseGroups(" ", "Best");

        assertEquals("releasegroup:\"Best\"", server.last().query("query"));
    }

    private static final String MBID = "0b1c2d3e-0000-4000-8000-00000000abcd";

    private static String artistPage(int count, int size) {
        String groups = IntStream.range(0, size)
                .mapToObj(i -> releaseGroup("rg-" + i, QUEEN))
                .collect(Collectors.joining(","));
        return "{\"release-group-count\":" + count + ",\"release-groups\":[" + groups + "]}";
    }

    @Test
    void findsTheArtistAndBrowsesItsReleaseGroups() {
        server.answer(request -> request.path().equals("/ws/2/artist")
                ? Reply.ok("{\"artists\":[{\"id\":\"artist-1\",\"name\":\"Queen\"}]}")
                : Reply.ok(artistPage(101, "0".equals(request.query("offset")) ? 100 : 1)));

        List<AlbumCandidate> found = client().getArtistReleaseGroups("AC/DC");

        assertEquals(101, found.size());
        assertEquals("artist-1", found.getFirst().artistMbId());
        assertEquals("artist:\"AC\\/DC\"", server.requests().getFirst().query("query"));
        assertEquals("1", server.requests().getFirst().query("limit"));
        assertEquals("artist-1", server.last().query("artist"));
        assertEquals("artist-credits", server.last().query("inc"));
        assertEquals("100", server.last().query("offset"));
        assertEquals(3, server.requests().size());
        assertEquals(List.of(1100L, 1100L), waits);
    }

    @Test
    void readsAtMostFivePagesOfAnArtist() {
        server.answer(request -> Reply.ok(artistPage(900, 100)));

        assertEquals(500, client().getArtistReleaseGroups(MBID).size());
        assertEquals(5, server.requests().size());
        assertEquals(MBID, server.last().query("artist"));
    }

    @Test
    void findsNothingForAnUnknownOrEmptyArtist() {
        server.answer(request -> Reply.ok("{\"artists\":[]}"));

        assertEquals(List.of(), client().getArtistReleaseGroups(" "));
        assertTrue(server.requests().isEmpty());
        assertEquals(List.of(), client().getArtistReleaseGroups("Nobody"));
        assertEquals(1, server.requests().size());
    }

    @Test
    void readsAReleaseGroupById() {
        server.answer(request -> Reply.ok(releaseGroup(MBID, QUEEN)));

        AlbumCandidate found = client().getReleaseGroup(MBID).orElseThrow();

        assertEquals(MBID, found.musicbrainzId());
        assertEquals("Queen", found.artist());
        assertEquals("/ws/2/release-group/" + MBID, server.last().path());
        assertEquals("artist-credits", server.last().query("inc"));
    }

    @Test
    void turnsAReleaseIntoItsReleaseGroup() {
        server.answer(request -> Reply.ok("{" + QUEEN + ",\"release-group\":" + releaseGroup("rg-1", "") + "}"));

        AlbumCandidate found = client().getReleaseGroupOfRelease(MBID).orElseThrow();

        assertEquals("rg-1", found.musicbrainzId());
        assertEquals("Queen", found.artist());
        assertEquals("/ws/2/release/" + MBID, server.last().path());
        assertEquals("release-groups+artist-credits", server.last().query("inc"));
    }

    @Test
    void findsNothingForAMissingIdAndNeverAsksForSomethingElse() {
        server.answer(request -> Reply.status(404));

        assertTrue(client().getReleaseGroup(MBID).isEmpty());
        assertTrue(client().getReleaseGroupOfRelease(MBID).isEmpty());
        assertTrue(client().getReleaseGroup("../artist").isEmpty());
        assertTrue(client().getReleaseGroupOfRelease("rg-1").isEmpty());
        assertEquals(2, server.requests().size());
        assertThrows(MusicBrainzException.class, () -> client().getReleaseTracks("edition"));
    }
}
