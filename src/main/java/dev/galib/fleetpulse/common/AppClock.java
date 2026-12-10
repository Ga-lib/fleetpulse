package dev.galib.fleetpulse.common;

import jakarta.enterprise.context.ApplicationScoped;
import java.time.Instant;

/** The single source of "now" for the service, so tests can move time forward deterministically. */
@ApplicationScoped
public class AppClock {

    public Instant now() {
        return Instant.now();
    }
}
