package org.hoohoot.bridge.adapter.out.musicbrainz;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import org.hoohoot.bridge.domain.MusicBrainzException;

@ApplicationScoped
public class MusicBrainzRateLimiter {

    private static final long SPACING_MS = 1100;

    private final LongSupplier now;
    private final LongConsumer wait;
    private long nextSlot = Long.MIN_VALUE;

    public MusicBrainzRateLimiter() {
        this(() -> System.nanoTime() / 1_000_000, MusicBrainzRateLimiter::sleep);
    }

    MusicBrainzRateLimiter(LongSupplier now, LongConsumer wait) {
        this.now = now;
        this.wait = wait;
    }

    void acquire() {
        long delay = reserve();
        if (delay > 0) {
            pause(delay);
        }
    }

    void pause(long milliseconds) {
        wait.accept(milliseconds);
    }

    private synchronized long reserve() {
        long current = now.getAsLong();
        long start = Math.max(current, nextSlot);
        nextSlot = start + SPACING_MS;
        return start - current;
    }

    private static void sleep(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MusicBrainzException("MusicBrainz request was interrupted");
        }
    }
}
