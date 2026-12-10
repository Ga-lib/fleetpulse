package dev.galib.fleetpulse;

import dev.galib.fleetpulse.common.AppClock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

/** A clock the tests move by hand. Each test starts one day after the previous one. */
public class TestClock extends AppClock {
    private static final AtomicLong DAY = new AtomicLong();
    private Instant now;

    public static TestClock fresh() {
        TestClock c = new TestClock();
        c.now = Instant.parse("2030-01-01T00:00:00Z").plus(Duration.ofDays(DAY.incrementAndGet()));
        return c;
    }

    @Override
    public Instant now() {
        return now;
    }

    public void advance(Duration d) {
        now = now.plus(d);
    }
}
