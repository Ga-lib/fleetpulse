package dev.galib.fleetpulse.device;

import dev.galib.fleetpulse.common.ApiException;
import dev.galib.fleetpulse.common.AppClock;
import dev.galib.fleetpulse.common.Validation;
import dev.galib.fleetpulse.device.DeviceDtos.HeartbeatAck;
import dev.galib.fleetpulse.device.DeviceDtos.HeartbeatRequest;
import dev.galib.fleetpulse.incident.IncidentService;
import dev.galib.fleetpulse.incident.IncidentType;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Handles a device's periodic "I'm alive" message. A healthy heartbeat closes any outage or fault
 * incidents on its own; a heartbeat with a fault code opens a fault incident with the catalogue severity.
 */
@ApplicationScoped
public class HeartbeatService {
    private final AppClock clock;
    private final Validation validation;
    private final IncidentService incidents;
    private final MeterRegistry metrics;

    public HeartbeatService(AppClock clock, Validation validation, IncidentService incidents, MeterRegistry metrics) {
        this.clock = clock;
        this.validation = validation;
        this.incidents = incidents;
        this.metrics = metrics;
    }

    @Transactional
    public HeartbeatAck receive(UUID deviceId, String token, HeartbeatRequest request) {
        HeartbeatRequest req = request == null ? new HeartbeatRequest(null, null) : request;
        validation.check(req);
        Device d = Device.findById(deviceId);
        // Unknown device and wrong token get the same answer, so device IDs cannot be probed.
        if (d == null || !DeviceTokens.matches(token, d.tokenHash)) {
            throw new ApiException(401, "INVALID_DEVICE_TOKEN", "Unknown device or wrong device token.");
        }
        Instant now = clock.now();
        d.lastSeenAt = now;
        d.temperatureC = req.temperatureC();
        incidents.autoResolve(d, IncidentType.HEARTBEAT_MISSED, "Heartbeats resumed.");

        String code = req.errorCode() == null || req.errorCode().isBlank() ? null : req.errorCode();
        if (code == null) {
            d.status = DeviceStatus.ONLINE;
            d.lastErrorCode = null;
            incidents.autoResolve(d, IncidentType.DEVICE_FAULT, "Device reports healthy again.");
        } else {
            d.status = DeviceStatus.DEGRADED;
            d.lastErrorCode = code;
            FaultCatalog.Fault fault = FaultCatalog.lookup(code);
            incidents.openIfNew(d, IncidentType.DEVICE_FAULT, code, fault.severity(),
                    fault.description() + " at " + d.name);
        }
        metrics.counter("fleetpulse.heartbeats", "status", d.status.name()).increment();
        return new HeartbeatAck(d.status, now.plus(Duration.ofSeconds(d.heartbeatIntervalSec)));
    }
}
