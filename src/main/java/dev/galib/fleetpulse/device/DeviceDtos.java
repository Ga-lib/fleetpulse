package dev.galib.fleetpulse.device;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

public final class DeviceDtos {
    private DeviceDtos() {
    }

    public record RegisterDeviceRequest(
            @NotBlank @Size(max = 60) @Pattern(regexp = "[A-Za-z0-9._-]+", message = "letters, digits, dot, dash or underscore only")
            String externalId,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 40) String kind,
            @NotBlank @Size(max = 160) String location,
            boolean critical,
            @Min(5) @Max(3600) int heartbeatIntervalSec) {
    }

    public record DeviceView(UUID id, String externalId, String name, String kind, String location, boolean critical,
                             int heartbeatIntervalSec, DeviceStatus status, Instant lastSeenAt, String lastErrorCode,
                             Double temperatureC, Instant registeredAt) {

        public static DeviceView of(Device d) {
            return new DeviceView(d.id, d.externalId, d.name, d.kind, d.location, d.critical, d.heartbeatIntervalSec,
                    d.status, d.lastSeenAt, d.lastErrorCode, d.temperatureC, d.registeredAt);
        }
    }

    /** Returned once, at registration. The token cannot be read again later. */
    public record RegisteredDevice(DeviceView device, String deviceToken) {
    }

    public record HeartbeatRequest(
            @Size(max = 40) @Pattern(regexp = "[A-Z0-9_]*", message = "upper-case letters, digits and underscores only")
            String errorCode,
            @DecimalMin("-50") @DecimalMax("150") Double temperatureC) {
    }

    public record HeartbeatAck(DeviceStatus status, Instant nextHeartbeatBefore) {
    }
}
