package org.hoohoot.bridge.application;

import java.time.Duration;
import java.time.Instant;

public interface RunClock {

    Instant now();

    void pause(Duration duration);

    static RunClock system() {
        return new RunClock() {
            @Override
            public Instant now() {
                return Instant.now();
            }

            @Override
            public void pause(Duration duration) {
                try {
                    Thread.sleep(duration);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("The wait was interrupted", e);
                }
            }
        };
    }
}
