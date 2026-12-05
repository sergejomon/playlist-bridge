package org.hoohoot.bridge.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class AlbumCandidates {

    private AlbumCandidates() {
    }

    public static AlbumCandidate addTrackIds(AlbumCandidate candidate, List<String> found, List<String> probable) {
        List<String> matched = union(candidate.matchedTrackIds(), found);
        List<String> others = union(orEmpty(candidate.probableTrackIds()), probable).stream()
                .filter(id -> !matched.contains(id))
                .toList();
        return new AlbumCandidate(candidate.musicbrainzId(), candidate.name(), candidate.artist(), candidate.artistMbId(),
                candidate.year(), candidate.type(), candidate.secondaryTypes(), candidate.trackCount(), matched,
                others.isEmpty() ? null : others);
    }

    public static void merge(Map<String, AlbumCandidate> found, List<AlbumCandidate> results) {
        merge(found, results, null, false);
    }

    public static void merge(Map<String, AlbumCandidate> found, List<AlbumCandidate> results, String trackId,
            boolean probable) {
        for (AlbumCandidate result : results) {
            List<String> own = trackId == null ? List.of() : List.of(trackId);
            List<String> matched = union(result.matchedTrackIds(), probable ? List.of() : own);
            List<String> likely = union(orEmpty(result.probableTrackIds()), probable ? own : List.of());
            AlbumCandidate existing = found.get(result.musicbrainzId());
            AlbumCandidate target = existing == null ? withoutTracks(result) : filled(existing, result);
            found.put(result.musicbrainzId(), addTrackIds(target, matched, likely));
        }
    }

    public static List<AlbumCandidate> rank(Collection<AlbumCandidate> candidates, String albumName) {
        return candidates.stream().sorted(order(albumName)).toList();
    }

    public static String preselect(AlbumGroup group) {
        if (group.candidates().size() == 1) {
            AlbumCandidate only = group.candidates().getFirst();
            return AlbumOwner.VARIOUS_ARTISTS_NAME.equals(only.artist()) ? null : only.musicbrainzId();
        }
        List<AlbumCandidate> fullAlbums = group.candidates().stream()
                .filter(candidate -> isFullAlbum(candidate)
                        && Matching.artistOverlap(List.of(group.artistName()), candidate.artist())
                        && group.tracks().stream()
                                .allMatch(track -> candidate.matchedTrackIds().contains(track.spotifyTrack().id())))
                .toList();
        if (fullAlbums.size() == 1) {
            return fullAlbums.getFirst().musicbrainzId();
        }
        List<AlbumCandidate> sameName = fullAlbums.stream()
                .filter(candidate -> sameTitle(candidate, group.albumName()))
                .toList();
        return sameName.size() == 1 ? sameName.getFirst().musicbrainzId() : null;
    }

    public static AlbumGroup applySearch(AlbumGroup group, SearchMode mode, Map<String, AlbumCandidate> results) {
        AlbumGroup.LastSearch lastSearch = new AlbumGroup.LastSearch(mode, results.size());
        if (results.isEmpty()) {
            return updated(group, group.candidates(), group.selectedCandidateId(), lastSearch);
        }
        Map<String, AlbumCandidate> found = new LinkedHashMap<>(results);
        AlbumCandidate selected = group.candidates().stream()
                .filter(candidate -> candidate.musicbrainzId().equals(group.selectedCandidateId()))
                .findFirst()
                .orElse(null);
        if (selected != null) {
            merge(found, List.of(selected));
        }
        AlbumGroup ranked = updated(group, rank(found.values(), group.albumName()), group.selectedCandidateId(), lastSearch);
        return selected != null ? ranked : updated(ranked, ranked.candidates(), preselect(ranked), lastSearch);
    }

    private static AlbumGroup updated(AlbumGroup group, List<AlbumCandidate> candidates, String selectedCandidateId,
            AlbumGroup.LastSearch lastSearch) {
        return new AlbumGroup(group.spotifyAlbumId(), group.albumName(), group.artistName(), group.tracks(),
                new ArrayList<>(candidates), selectedCandidateId, group.skipped(), lastSearch);
    }

    private static List<String> orEmpty(List<String> values) {
        return Objects.requireNonNullElse(values, List.of());
    }

    private static List<String> union(List<String> first, List<String> second) {
        return List.copyOf(Stream.concat(first.stream(), second.stream())
                .collect(Collectors.toCollection(LinkedHashSet::new)));
    }

    private static AlbumCandidate withoutTracks(AlbumCandidate candidate) {
        return new AlbumCandidate(candidate.musicbrainzId(), candidate.name(), candidate.artist(), candidate.artistMbId(),
                candidate.year(), candidate.type(), candidate.secondaryTypes(), candidate.trackCount(), List.of(), null);
    }

    private static AlbumCandidate filled(AlbumCandidate existing, AlbumCandidate result) {
        return new AlbumCandidate(
                existing.musicbrainzId(),
                Text.present(existing.name()) ? existing.name() : result.name(),
                Text.present(existing.artist()) ? existing.artist() : result.artist(),
                first(existing.artistMbId(), result.artistMbId()),
                first(existing.year(), result.year()),
                first(existing.type(), result.type()),
                first(existing.secondaryTypes(), result.secondaryTypes()),
                first(existing.trackCount(), result.trackCount()),
                existing.matchedTrackIds(),
                existing.probableTrackIds());
    }

    private static <T> T first(T value, T fallback) {
        return value != null ? value : fallback;
    }

    private static boolean isFullAlbum(AlbumCandidate candidate) {
        return "Album".equals(candidate.type()) && orEmpty(candidate.secondaryTypes()).isEmpty();
    }

    private static int typeRank(AlbumCandidate candidate) {
        if (isFullAlbum(candidate)) {
            return 0;
        }
        if ("EP".equals(candidate.type())) {
            return 1;
        }
        if ("Single".equals(candidate.type())) {
            return 2;
        }
        return 3;
    }

    private static boolean sameTitle(AlbumCandidate candidate, String albumName) {
        String title = Matching.normalize(albumName);
        return !title.isEmpty() && Matching.normalize(candidate.name()).equals(title);
    }

    private static int coveredCount(AlbumCandidate candidate) {
        return candidate.matchedTrackIds().size() + orEmpty(candidate.probableTrackIds()).size();
    }

    private static Comparator<AlbumCandidate> order(String albumName) {
        return Comparator.comparingInt(AlbumCandidates::coveredCount).reversed()
                .thenComparing(candidate -> candidate.matchedTrackIds().size(), Comparator.reverseOrder())
                .thenComparing(candidate -> !sameTitle(candidate, albumName))
                .thenComparingInt(AlbumCandidates::typeRank)
                .thenComparing(AlbumCandidate::year, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(AlbumCandidate::musicbrainzId);
    }
}
