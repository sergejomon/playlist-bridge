package org.hoohoot.bridge.domain;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class Matching {

    private static final String SPACES = "\\t\\n\\x0B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF";
    private static final String S = "[" + SPACES + "]";
    private static final int IGNORE_CASE = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;

    private static final Pattern APOSTROPHES = Pattern.compile("[\\u2018\\u2019\\u201A\\u201B\\u02BC\\u00B4`]");
    private static final Pattern BRACKETED = Pattern.compile("\\(([^)]*)\\)|\\[([^\\]]*)\\]");
    private static final Pattern DASH = Pattern.compile(
            S + "+[-\\u2013\\u2014]" + S + "*|" + S + "*[-\\u2013\\u2014]" + S + "+");
    private static final Pattern SUFFIX_WORD = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(?:re-?master(?:ed)?|deluxe|bonus|edition|version|remix(?:ed)?|live|mono|stereo|anniversary|expanded|acoustic|instrumental|karaoke|demo)(?![\\p{L}\\p{N}])",
            IGNORE_CASE);
    private static final Pattern VERSION_WORD = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(?:reprise|live|remix(?:ed)?|acoustic|instrumental|karaoke|demo)(?![\\p{L}\\p{N}])");
    private static final Pattern REMASTER_PHRASE = Pattern.compile(
            "(?:\\d{4}" + S + "+)?(?:digital(?:ly)?" + S + "+)?re-?master(?:ed)?(?:" + S + "+\\d{4})?");
    private static final Pattern FEATURING = Pattern.compile(
            "^" + S + "*(?:feat|ft|featuring)(?![\\p{L}\\p{N}])");
    private static final Pattern NUMBERED_PART = Pattern.compile(
            "^" + S + "*(?:part|pt|volume|vol|number|no|chapter|ch)\\.?" + S + "*(?:\\d+|(?=[ivxlcdm])m{0,3}(?:cm|cd|d?c{0,3})(?:xc|xl|l?x{0,3})(?:ix|iv|v?i{0,3}))" + S + "*\\z",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern CREDIT_SEPARATOR = Pattern.compile(
            "[,;&()\\[\\]\\u2022\\u00B7|\\u3001]|" + S + "[/+x\\u00D7]" + S + "|(?<![\\p{L}\\p{N}])(?:feat|ft|featuring|with|and|vs)(?![\\p{L}\\p{N}])\\.?");
    private static final Pattern NOT_TEXT = Pattern.compile("[^\\p{L}\\p{M}\\p{N}_'" + SPACES + "]");
    private static final Pattern SPACE_RUN = Pattern.compile(S + "+");
    private static final Pattern OUTER_SPACE = Pattern.compile("^" + S + "+|(?<!" + S + ")" + S + "+\\z");
    private static final Pattern LETTER_OR_NUMBER = Pattern.compile("[\\p{L}\\p{N}]");
    private static final Pattern ALBUM_SEPARATOR = Pattern.compile("[-\\u2013\\u2014:/]");
    private static final Pattern VERSION_SEPARATOR = Pattern.compile("[/,;]");

    private static final Set<String> LEADING_ARTICLE = Set.of("the", "a", "an", "le", "la", "les");
    private static final Set<String> ALBUM_NOISE = Set.of("original", "motion", "soundtrack", "ost", "score", "bof", "music", "from", "deluxe", "edition", "version", "remaster", "remastered", "expanded", "anniversary");
    private static final Set<String> GENERIC_ALBUM = Set.of("greatest", "hits", "best", "essential", "collection", "anthology", "ultimate", "gold", "live", "various", "top", "chansons", "compilation");
    private static final int DEFAULT_TOLERANCE_MS = 3000;
    private static final int ROUGH_LENGTH_MS = 10000;

    private Matching() {
    }

    private record Found(
            NavidromeSong navidromeMatch,
            TrackMatch.Confidence confidence,
            TrackMatch.MatchMethod matchMethod,
            NavidromeSong closest,
            Boolean doubtful) {

        static Found none(NavidromeSong closest) {
            return new Found(null, TrackMatch.Confidence.NONE, null, closest, null);
        }
    }

    private record Title(String base, List<String> qualifiers) {
    }

    private record Search(String query, int count) {
    }

    private record Evaluated(NavidromeSong song, int score, boolean sure, boolean byAlbum) {
    }

    private static String fold(String text) {
        String straight = APOSTROPHES.matcher(text).replaceAll("'");
        return Normalizer.normalize(straight, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    private static String trim(String text) {
        return OUTER_SPACE.matcher(text).replaceAll("");
    }

    private static String collapse(String text) {
        return SPACE_RUN.matcher(trim(text)).replaceAll(" ");
    }

    private static String clean(String text) {
        String cleaned = collapse(NOT_TEXT.matcher(text).replaceAll(""));
        return LETTER_OR_NUMBER.matcher(cleaned).find() ? cleaned : "";
    }

    private static List<String> words(String text) {
        return Arrays.stream(text.split(" ")).filter(word -> !word.isEmpty()).toList();
    }

    private static Title splitTitle(String title) {
        List<String> qualifiers = new ArrayList<>();
        String bare = BRACKETED.matcher(title).replaceAll(found -> {
            String inner = Objects.requireNonNullElse(found.group(1) != null ? found.group(1) : found.group(2), "");
            if (NUMBERED_PART.matcher(inner).find()) {
                return Matcher.quoteReplacement(" " + found.group() + " ");
            }
            qualifiers.add(inner);
            return " ";
        });
        for (MatchResult dash : DASH.matcher(bare).results().toList()) {
            String[] suffixes = DASH.split(bare.substring(dash.end()), -1);
            if (SUFFIX_WORD.matcher(suffixes[0]).find()) {
                return new Title(bare.substring(0, dash.start()),
                        Stream.concat(qualifiers.stream(), Arrays.stream(suffixes)).toList());
            }
        }
        return new Title(bare, qualifiers);
    }

    public static String normalize(String text) {
        return clean(splitTitle(fold(text)).base());
    }

    private static String searchTitle(String title) {
        return collapse(splitTitle(title).base());
    }

    public static String versionKey(String title) {
        return splitTitle(fold(title)).qualifiers().stream()
                .filter(q -> !FEATURING.matcher(q).find() && VERSION_WORD.matcher(q).find())
                .flatMap(q -> words(clean(VERSION_SEPARATOR.matcher(REMASTER_PHRASE.matcher(q).replaceAll(" ")).replaceAll(" "))).stream())
                .map(word -> word.equals("remixed") ? "remix" : word)
                .filter(word -> !word.equals("version"))
                .collect(Collectors.toCollection(TreeSet::new))
                .stream()
                .collect(Collectors.joining(" "));
    }

    public static boolean durationClose(int aMs, int bSeconds) {
        return durationClose(aMs, bSeconds, DEFAULT_TOLERANCE_MS);
    }

    public static boolean durationClose(int aMs, int bSeconds, int toleranceMs) {
        return Math.abs(aMs - bSeconds * 1000L) <= toleranceMs;
    }

    private static String artistName(String artist) {
        return clean(fold(artist));
    }

    private static List<String> creditNames(String artist) {
        return Arrays.stream(CREDIT_SEPARATOR.split(fold(artist), -1))
                .map(Matching::clean)
                .filter(name -> !name.isEmpty())
                .toList();
    }

    private static boolean sameArtist(String a, String b) {
        String left = artistName(a);
        String right = artistName(b);
        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }
        if (left.equals(right)) {
            return true;
        }
        List<String> leftNames = creditNames(a);
        List<String> rightNames = creditNames(b);
        return containsRun(leftNames, rightNames) || containsRun(rightNames, leftNames);
    }

    public static boolean artistOverlap(List<String> spotifyArtists, String navidromeArtist) {
        return spotifyArtists.stream().anyMatch(artist -> sameArtist(artist, navidromeArtist));
    }

    public static boolean isRejected(TrackMatch match) {
        return Boolean.TRUE.equals(match.doubtful()) && Boolean.FALSE.equals(match.userAccepted());
    }

    public static boolean matchCounts(TrackMatch match) {
        if (match.navidromeMatch() == null || match.confidence() == TrackMatch.Confidence.NONE) {
            return false;
        }
        return !Boolean.TRUE.equals(match.doubtful()) || Boolean.TRUE.equals(match.userAccepted());
    }

    public static List<TrackMatch> matchTracks(List<SpotifyTrack> tracks, SongSearch navidrome) {
        List<TrackMatch> results = new ArrayList<>();
        for (int i = 0; i < tracks.size(); i++) {
            SpotifyTrack track = tracks.get(i);
            Found found = findBestMatch(track, navidrome);
            results.add(new TrackMatch(i, track, found.navidromeMatch(), found.confidence(), found.matchMethod(),
                    found.closest(), found.doubtful(), null));
        }
        return results;
    }

    private static Found findBestMatch(SpotifyTrack track, SongSearch navidrome) {
        Map<String, NavidromeSong> seen = new LinkedHashMap<>();
        Found best = Found.none(null);
        for (Search search : searchesFor(track)) {
            for (NavidromeSong song : navidrome.search(search.query(), search.count())) {
                seen.put(song.id(), song);
            }
            best = pickMatch(track, List.copyOf(seen.values()));
            if (best.confidence() != TrackMatch.Confidence.NONE && !Boolean.TRUE.equals(best.doubtful())) {
                return best;
            }
        }
        return best.confidence() == TrackMatch.Confidence.NONE
                ? Found.none(closestSong(track, List.copyOf(seen.values())))
                : best;
    }

    private static List<Search> searchesFor(SpotifyTrack track) {
        List<String> album = albumTokens(track.album());
        String firstArtist = track.artists().isEmpty() ? "" : track.artists().getFirst();
        return Stream.of(
                        new Search(Stream.of(firstArtist, track.name())
                                .filter(part -> !part.isEmpty())
                                .collect(Collectors.joining(" ")), 20),
                        new Search(searchTitle(track.name()), 50),
                        new Search(isSpecificAlbum(album) ? String.join(" ", album) : "", 100))
                .filter(search -> !search.query().isEmpty())
                .toList();
    }

    private static List<String> withoutArticle(List<String> tokens) {
        return tokens.size() > 1 && LEADING_ARTICLE.contains(tokens.getFirst()) ? tokens.subList(1, tokens.size()) : tokens;
    }

    private static List<String> titleTokens(String title) {
        return withoutArticle(words(normalize(title)));
    }

    private static List<String> albumTokens(String album) {
        String unbracketed = BRACKETED.matcher(fold(album)).replaceAll(" ");
        String spaced = ALBUM_SEPARATOR.matcher(unbracketed).replaceAll(" ");
        return withoutArticle(words(clean(spaced)).stream().filter(word -> !ALBUM_NOISE.contains(word)).toList());
    }

    private static boolean isSpecificAlbum(List<String> tokens) {
        return tokens.size() >= 3 && tokens.stream().noneMatch(GENERIC_ALBUM::contains);
    }

    private static boolean containsRun(List<String> longer, List<String> shorter) {
        if (shorter.isEmpty()) {
            return false;
        }
        for (int start = 0; start + shorter.size() <= longer.size(); start++) {
            if (longer.subList(start, start + shorter.size()).equals(shorter)) {
                return true;
            }
        }
        return false;
    }

    private static boolean sameAlbum(String a, String b) {
        List<String> left = albumTokens(a);
        List<String> right = albumTokens(b);
        if (left.isEmpty() || right.isEmpty()) {
            return false;
        }
        if (String.join(" ", left).equals(String.join(" ", right))) {
            return true;
        }
        return isSpecificAlbum(left) && isSpecificAlbum(right) && (containsRun(left, right) || containsRun(right, left));
    }

    private static NavidromeSong closestSong(SpotifyTrack track, List<NavidromeSong> songs) {
        List<String> title = titleTokens(track.name());
        Comparator<NavidromeSong> nearest = Comparator
                .comparing((NavidromeSong song) -> !sameAlbum(track.album(), song.album()))
                .thenComparing(song -> !artistOverlap(track.artists(), song.artist()))
                .thenComparingLong(song -> Math.abs(song.duration() * 1000L - track.durationMs()));
        return songs.stream()
                .filter(song -> {
                    List<String> other = titleTokens(song.title());
                    return containsRun(other, title) || containsRun(title, other);
                })
                .sorted(nearest)
                .findFirst()
                .orElse(null);
    }

    public static String normalizeIsrc(String isrc) {
        return trim(Objects.requireNonNullElse(isrc, "").replace("-", "")).toUpperCase(Locale.ROOT);
    }

    private static boolean hasIsrc(NavidromeSong song, String isrc) {
        return Stream.concat(
                        Stream.of(Objects.requireNonNullElse(song.isrc(), "")),
                        Objects.requireNonNullElse(song.isrcs(), List.<String>of()).stream())
                .anyMatch(value -> normalizeIsrc(value).equals(isrc));
    }

    private static NavidromeSong preferredSong(SpotifyTrack track, List<NavidromeSong> songs) {
        String album = normalize(track.album());
        List<NavidromeSong> onAlbum = album.isEmpty()
                ? List.of()
                : songs.stream().filter(song -> normalize(song.album()).equals(album)).toList();
        List<NavidromeSong> pool = onAlbum.isEmpty() ? songs : onAlbum;
        return pool.stream().min(Comparator.comparing(NavidromeSong::id)).orElseThrow();
    }

    private static Evaluated evaluate(SpotifyTrack track, NavidromeSong song) {
        List<String> spotifyTitle = titleTokens(track.name());
        List<String> songTitle = titleTokens(song.title());
        if (spotifyTitle.isEmpty() || songTitle.isEmpty()) {
            return null;
        }
        boolean equal = String.join(" ", spotifyTitle).equals(String.join(" ", songTitle));
        boolean album = sameAlbum(track.album(), song.album());
        boolean near = !equal && Math.min(spotifyTitle.size(), songTitle.size()) >= 2
                && (containsRun(songTitle, spotifyTitle) || containsRun(spotifyTitle, songTitle));
        if (!equal && !(near && album)) {
            return null;
        }
        boolean artist = artistOverlap(track.artists(), song.artist());
        boolean known = track.durationMs() > 0 && song.duration() > 0;
        boolean length = known && durationClose(track.durationMs(), song.duration());
        boolean roughLength = known && durationClose(track.durationMs(), song.duration(), ROUGH_LENGTH_MS);
        boolean named = !artistName(song.artist()).isEmpty()
                && track.artists().stream().anyMatch(name -> !artistName(name).isEmpty());
        boolean specific = artist || isSpecificAlbum(albumTokens(track.album()));
        if (!artist && !(album && specific) && (!length || !named)) {
            return null;
        }
        if (near && !artist && !roughLength) {
            return null;
        }
        boolean version = versionKey(track.name()).equals(versionKey(song.title()));
        boolean byArtist = equal && artist && version && length;
        boolean byAlbum = equal && album && version && roughLength && specific;
        int score = (equal ? 16 : 0) + (artist ? 8 : 0) + (version ? 4 : 0) + (length ? 2 : 0) + (album ? 1 : 0);
        return new Evaluated(song, score, byArtist || byAlbum, byAlbum && !byArtist);
    }

    private static Found pickMatch(SpotifyTrack track, List<NavidromeSong> candidates) {
        String isrc = normalizeIsrc(track.isrc());
        if (!isrc.isEmpty()) {
            List<NavidromeSong> isrcMatches = candidates.stream().filter(song -> hasIsrc(song, isrc)).toList();
            if (!isrcMatches.isEmpty()) {
                return new Found(preferredSong(track, isrcMatches), TrackMatch.Confidence.EXACT,
                        TrackMatch.MatchMethod.ISRC, null, false);
            }
        }

        List<Evaluated> evaluated = candidates.stream()
                .map(song -> evaluate(track, song))
                .filter(Objects::nonNull)
                .toList();
        if (evaluated.isEmpty()) {
            return Found.none(null);
        }
        List<Evaluated> sure = evaluated.stream().filter(Evaluated::sure).toList();
        List<Evaluated> pool = sure.isEmpty() ? evaluated : sure;
        int score = pool.stream().mapToInt(Evaluated::score).max().orElseThrow();
        List<Evaluated> top = pool.stream().filter(e -> e.score() == score).toList();
        NavidromeSong song = preferredSong(track, top.stream().map(Evaluated::song).toList());
        boolean byAlbum = top.stream().anyMatch(e -> e.song() == song && e.byAlbum());
        return new Found(song,
                sure.isEmpty() ? TrackMatch.Confidence.LOW : TrackMatch.Confidence.HIGH,
                byAlbum ? TrackMatch.MatchMethod.TITLE_ALBUM : TrackMatch.MatchMethod.TITLE_ARTIST,
                null,
                sure.isEmpty());
    }
}
