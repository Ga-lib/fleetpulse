package dev.galib.fleetpulse.monitor;

import dev.galib.fleetpulse.common.AppClock;
import dev.galib.fleetpulse.device.Device;
import dev.galib.fleetpulse.device.DeviceStatus;
import dev.galib.fleetpulse.incident.IncidentService;
import dev.galib.fleetpulse.incident.IncidentType;
import dev.galib.fleetpulse.incident.Severity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.time.Instant;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * The watchdog. Each sweep marks devices that went silent as OFFLINE (opening an incident: P1 for
 * critical devices, P2 otherwise) and escalates incidents nobody acknowledged in time.
 */
@ApplicationScoped
public class MonitorService {
    private final AppClock clock;
    private final IncidentService incidents;
    private final int missedBeats;

    public MonitorService(AppClock clock, IncidentService incidents,
                          @ConfigProperty(name = "fleetpulse.missed-beats") int missedBeats) {
        this.clock = clock;
        this.incidents = incidents;
        this.missedBeats = missedBeats;
    }

    public record SweepResult(int wentOffline, int escalated) {
    }

    @Transactional
    public SweepResult sweep() {
        Instant now = clock.now();
        int offline = 0;
        for (Device d : Device.reporting()) {
            if (now.isAfter(d.silentAfter(missedBeats))) {
                d.status = DeviceStatus.OFFLINE;
                long silentFor = java.time.Duration.between(d.lastSeenAt, now).toSeconds();
                incidents.openIfNew(d, IncidentType.HEARTBEAT_MISSED, null, d.critical ? Severity.P1 : Severity.P2,
                        "No heartbeat from " + d.name + " for " + silentFor + " s");
                offline++;
            }
        }
        return new SweepResult(offline, incidents.escalateDue());
    }
}
