package org.hoohoot.bridge.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

public record MusicBrainzReference(Kind kind, String id) {

    public enum Kind {
        RELEASE_GROUP,
        RELEASE,
        EITHER
    }

    private static final Pattern MBID = Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final List<String> SCHEMES = List.of("http", "https");
    private static final List<String> HOSTS = List.of("musicbrainz.org", "www.musicbrainz.org", "beta.musicbrainz.org");

    public static boolean isMbid(String text) {
        return MBID.matcher(text).matches();
    }

    public static Optional<MusicBrainzReference> parse(String text) {
        String value = text == null ? "" : text.strip();
        if (isMbid(value)) {
            return Optional.of(of(Kind.EITHER, value));
        }
        try {
            return link(new URI(value));
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
    }

    private static Optional<MusicBrainzReference> link(URI url) {
        if (url.getScheme() == null || url.getHost() == null
                || !SCHEMES.contains(url.getScheme().toLowerCase(Locale.ROOT))
                || !HOSTS.contains(url.getHost().toLowerCase(Locale.ROOT))) {
            return Optional.empty();
        }
        String[] segments = url.getPath().split("/");
        if (segments.length < 3 || !isMbid(segments[2])) {
            return Optional.empty();
        }
        return switch (segments[1]) {
            case "release-group" -> Optional.of(of(Kind.RELEASE_GROUP, segments[2]));
            case "release" -> Optional.of(of(Kind.RELEASE, segments[2]));
            default -> Optional.empty();
        };
    }

    private static MusicBrainzReference of(Kind kind, String id) {
        return new MusicBrainzReference(kind, id.toLowerCase(Locale.ROOT));
    }
}
