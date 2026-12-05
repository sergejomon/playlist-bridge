package org.hoohoot.bridge.application;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public final class ArtistAdds {

    private record Add(Object by, boolean unknown, Instant until) {
    }

    private final Map<String, Add> adds = new HashMap<>();

    synchronized void added(String artistMbId, Object by, Instant now) {
        remember(artistMbId, by, false, now);
    }

    synchronized void unknown(String artistMbId, Object by, Instant now) {
        remember(artistMbId, by, true, now);
    }

    synchronized boolean isRecent(String artistMbId, Instant now) {
        return find(artistMbId, now).isPresent();
    }

    synchronized boolean isUnknownElsewhere(String artistMbId, Object asking, Instant now) {
        return find(artistMbId, now).filter(add -> add.unknown() && add.by() != asking).isPresent();
    }

    private void remember(String artistMbId, Object by, boolean unknown, Instant now) {
        adds.values().removeIf(add -> !now.isBefore(add.until()));
        adds.put(artistMbId, new Add(by, unknown, now.plus(RequestRun.WAIT_LIMIT)));
    }

    private Optional<Add> find(String artistMbId, Instant now) {
        return Optional.ofNullable(adds.get(artistMbId)).filter(add -> now.isBefore(add.until()));
    }
}
