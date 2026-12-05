package org.hoohoot.bridge.domain;

import java.util.ArrayList;
import java.util.List;

public final class Decisions {

    private Decisions() {
    }

    public static List<TrackMatch> decide(List<TrackMatch> matches, int position, boolean accepted) {
        TrackMatch match = matches.stream()
                .filter(m -> m.position() == position)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Match not found"));
        if (!Boolean.TRUE.equals(match.doubtful())) {
            throw new IllegalArgumentException("Only a doubtful match can be accepted or rejected");
        }
        List<TrackMatch> decided = new ArrayList<>(matches);
        decided.set(decided.indexOf(match), withDecision(match, accepted));
        return decided;
    }

    public static List<TrackMatch> keep(List<TrackMatch> fresh, List<TrackMatch> previous) {
        return new ArrayList<>(fresh.stream().map(match -> kept(match, previous)).toList());
    }

    private static TrackMatch kept(TrackMatch match, List<TrackMatch> previous) {
        if (!Boolean.TRUE.equals(match.doubtful()) || match.navidromeMatch() == null) {
            return match;
        }
        return previous.stream()
                .filter(m -> m.position() == match.position()
                        && m.spotifyTrack().id().equals(match.spotifyTrack().id()))
                .findFirst()
                .filter(original -> original.navidromeMatch() != null
                        && original.navidromeMatch().id().equals(match.navidromeMatch().id()))
                .map(original -> withDecision(match, original.userAccepted()))
                .orElse(match);
    }

    private static TrackMatch withDecision(TrackMatch match, Boolean accepted) {
        return new TrackMatch(match.position(), match.spotifyTrack(), match.navidromeMatch(), match.confidence(),
                match.matchMethod(), match.closest(), match.doubtful(), accepted);
    }
}
