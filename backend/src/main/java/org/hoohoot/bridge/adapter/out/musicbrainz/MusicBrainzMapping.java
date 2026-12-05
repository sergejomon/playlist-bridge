package org.hoohoot.bridge.adapter.out.musicbrainz;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.ArtistCredit;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.EditionMedium;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.EditionRelease;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.Medium;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.Recording;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.Release;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.ReleaseDetail;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.ReleaseGroup;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.Track;
import org.hoohoot.bridge.adapter.out.musicbrainz.MusicBrainzResponses.TrackRecording;
import org.hoohoot.bridge.domain.AlbumCandidate;
import org.hoohoot.bridge.domain.Edition;
import org.hoohoot.bridge.domain.ReleaseTrack;

final class MusicBrainzMapping {

    private static final String VARIOUS_ARTISTS_MBID = "89ad4ac3-39f7-470e-963a-56509c546377";
    private static final String VARIOUS_ARTISTS_NAME = "Various Artists";
    private static final String OFFICIAL = "Official";
    private static final Pattern LEADING_NUMBER = Pattern.compile("^\\d+");

    private MusicBrainzMapping() {
    }

    static List<AlbumCandidate> fromRecordings(List<Recording> recordings) {
        List<AlbumCandidate> candidates = new ArrayList<>();
        for (Recording recording : recordings) {
            for (Release release : orEmpty(recording.releases())) {
                if (present(release.status()) && !release.status().equals(OFFICIAL)) {
                    continue;
                }
                ReleaseGroup group = release.releaseGroup();
                if (group != null && present(group.id())) {
                    candidates.add(candidate(group, release.artistCredit(), recording.artistCredit()));
                }
            }
        }
        return candidates;
    }

    static List<AlbumCandidate> fromReleaseGroups(List<ReleaseGroup> groups) {
        return orEmpty(groups).stream()
                .filter(group -> present(group.id()))
                .map(group -> candidate(group, null, null))
                .toList();
    }

    static Optional<AlbumCandidate> fromReleaseGroup(ReleaseGroup group, List<ArtistCredit> releaseCredit) {
        return Optional.ofNullable(group)
                .filter(found -> present(found.id()))
                .map(found -> candidate(found, releaseCredit, null));
    }

    static List<Edition> editions(List<EditionRelease> releases) {
        return orEmpty(releases).stream()
                .map(MusicBrainzMapping::edition)
                .sorted(Comparator.comparing((Edition edition) -> !edition.official())
                        .thenComparing(edition -> edition.date() == null ? "9999" : edition.date())
                        .thenComparing(Edition::id))
                .toList();
    }

    static List<ReleaseTrack> tracks(ReleaseDetail release) {
        List<Medium> media = orEmpty(release.media());
        return IntStream.range(0, media.size())
                .boxed()
                .flatMap(index -> {
                    Medium medium = media.get(index);
                    int disc = medium.position() != null ? medium.position() : index + 1;
                    return orEmpty(medium.tracks()).stream().map(track -> track(disc, track));
                })
                .toList();
    }

    private static ReleaseTrack track(int disc, Track track) {
        TrackRecording recording = track.recording() != null
                ? track.recording()
                : new TrackRecording(null, null, null, null);
        List<ArtistCredit> credit = track.artistCredit() != null ? track.artistCredit() : recording.artistCredit();
        return new ReleaseTrack(
                disc,
                Objects.requireNonNullElse(track.number(), ""),
                Stream.of(track.title(), recording.title()).filter(Objects::nonNull).findFirst().orElse(""),
                join(orEmpty(credit)),
                track.length() != null ? track.length() : recording.length(),
                orEmpty(recording.isrcs()));
    }

    private static Edition edition(EditionRelease release) {
        List<EditionMedium> media = orEmpty(release.media());
        String formats = media.stream()
                .map(EditionMedium::format)
                .filter(MusicBrainzMapping::present)
                .distinct()
                .collect(Collectors.joining(" + "));
        Integer trackCount = media.isEmpty()
                ? null
                : media.stream().mapToInt(m -> m.trackCount() == null ? 0 : m.trackCount()).sum();
        return new Edition(
                release.id(),
                Objects.requireNonNullElse(release.title(), ""),
                orNull(release.date()),
                orNull(release.country()),
                orNull(formats),
                trackCount,
                OFFICIAL.equals(release.status()));
    }

    private static AlbumCandidate candidate(
            ReleaseGroup group, List<ArtistCredit> releaseCredit, List<ArtistCredit> recordingCredit) {
        List<ArtistCredit> credit = Stream.of(group.artistCredit(), releaseCredit, recordingCredit)
                .filter(c -> c != null && !c.isEmpty())
                .findFirst()
                .orElse(List.of());
        List<String> secondaryTypes = orEmpty(group.secondaryTypes());
        return new AlbumCandidate(
                group.id(),
                Objects.requireNonNullElse(group.title(), ""),
                join(credit),
                artistId(credit),
                year(group.firstReleaseDate()),
                orNull(group.primaryType()),
                secondaryTypes.isEmpty() ? null : secondaryTypes,
                null,
                List.of(),
                null);
    }

    private static String artistId(List<ArtistCredit> credit) {
        if (credit.size() != 1) {
            return null;
        }
        ArtistCredit single = credit.getFirst();
        if (single.artist() == null || !present(single.artist().id())) {
            return null;
        }
        boolean various = VARIOUS_ARTISTS_MBID.equals(single.artist().id())
                || VARIOUS_ARTISTS_NAME.equals(single.name());
        return various ? null : single.artist().id();
    }

    private static String join(List<ArtistCredit> credit) {
        return credit.stream()
                .map(c -> creditName(c) + Objects.requireNonNullElse(c.joinphrase(), ""))
                .collect(Collectors.joining());
    }

    private static String creditName(ArtistCredit credit) {
        if (credit.name() != null) {
            return credit.name();
        }
        return credit.artist() == null ? "" : Objects.requireNonNullElse(credit.artist().name(), "");
    }

    private static Integer year(String date) {
        if (date == null) {
            return null;
        }
        Matcher digits = LEADING_NUMBER.matcher(date.substring(0, Math.min(4, date.length())));
        return digits.find() ? Integer.valueOf(digits.group()) : null;
    }

    private static boolean present(String value) {
        return value != null && !value.isEmpty();
    }

    private static String orNull(String value) {
        return present(value) ? value : null;
    }

    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
