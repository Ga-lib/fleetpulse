package dev.galib.fleetpulse.incident;

import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Who is responsible at each escalation level, and how long each severity may stay
 * unacknowledged before it moves up a level.
 */
@ApplicationScoped
public class EscalationPolicy {
    public static final int MAX_LEVEL = 3;
    private static final String[] TARGETS = {"", "L1 on-call engineer", "L2 shift supervisor", "L3 operations manager"};

    private final Duration p1;
    private final Duration p2;
    private final Duration p3;

    public EscalationPolicy(@ConfigProperty(name = "fleetpulse.ack-timeout.p1") Duration p1,
                            @ConfigProperty(name = "fleetpulse.ack-timeout.p2") Duration p2,
                            @ConfigProperty(name = "fleetpulse.ack-timeout.p3") Duration p3) {
        this.p1 = p1;
        this.p2 = p2;
        this.p3 = p3;
    }

    public Duration ackTimeout(Severity severity) {
        return switch (severity) {
            case P1 -> p1;
            case P2 -> p2;
            case P3 -> p3;
        };
    }

    public static String target(int level) {
        return TARGETS[Math.max(1, Math.min(level, MAX_LEVEL))];
    }
}
