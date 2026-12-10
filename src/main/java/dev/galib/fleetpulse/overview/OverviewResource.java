package dev.galib.fleetpulse.overview;

import dev.galib.fleetpulse.common.AppClock;
import dev.galib.fleetpulse.device.Device;
import dev.galib.fleetpulse.device.DeviceStatus;
import dev.galib.fleetpulse.incident.Incident;
import dev.galib.fleetpulse.incident.IncidentStatus;
import dev.galib.fleetpulse.incident.Severity;
import dev.galib.fleetpulse.tenant.CurrentOperator;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/overview")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("operator")
@Tag(name = "Overview", description = "Numbers for the operations dashboard")
public class OverviewResource {
    private final CurrentOperator operator;
    private final AppClock clock;

    public OverviewResource(CurrentOperator operator, AppClock clock) {
        this.operator = operator;
        this.clock = clock;
    }

    /**
     * @param mttaSeconds mean time to acknowledge (people only), incidents opened in the last 7 days
     * @param mttrSeconds mean time to resolve, incidents opened in the last 7 days
     */
    public record Overview(int devices, Map<DeviceStatus, Integer> devicesByStatus,
                           Map<Severity, Integer> activeBySeverity, int unacknowledged, int escalated,
                           int openedLast24h, Double mttaSeconds, Double mttrSeconds) {
    }

    @GET
    @Operation(summary = "Fleet health and incident response numbers for your company")
    public Overview overview() {
        String tenant = operator.tenantId();
        Instant now = clock.now();

        Map<DeviceStatus, Integer> byStatus = new EnumMap<>(DeviceStatus.class);
        for (DeviceStatus s : DeviceStatus.values()) {
            byStatus.put(s, 0);
        }
        List<Device> devices = Device.list("tenantId", tenant);
        devices.forEach(d -> byStatus.merge(d.status, 1, Integer::sum));

        Map<Severity, Integer> bySeverity = new EnumMap<>(Severity.class);
        for (Severity s : Severity.values()) {
            bySeverity.put(s, 0);
        }
        List<Incident> active = Incident.list("tenantId = ?1 and status <> ?2", tenant, IncidentStatus.RESOLVED);
        active.forEach(i -> bySeverity.merge(i.severity, 1, Integer::sum));
        int unacked = (int) active.stream().filter(i -> i.status == IncidentStatus.OPEN).count();
        int escalated = (int) active.stream().filter(i -> i.escalationLevel > 1).count();

        List<Incident> week = Incident.list("tenantId = ?1 and openedAt >= ?2", tenant, now.minus(Duration.ofDays(7)));
        int last24h = (int) week.stream().filter(i -> i.openedAt.isAfter(now.minus(Duration.ofHours(24)))).count();
        OptionalDouble mtta = week.stream()
                .filter(i -> i.acknowledgedAt != null && i.acknowledgedBy != null && !"system".equals(i.acknowledgedBy))
                .mapToLong(i -> Duration.between(i.openedAt, i.acknowledgedAt).toSeconds()).average();
        OptionalDouble mttr = week.stream().filter(i -> i.resolvedAt != null)
                .mapToLong(i -> Duration.between(i.openedAt, i.resolvedAt).toSeconds()).average();

        return new Overview(devices.size(), byStatus, bySeverity, unacked, escalated, last24h,
                mtta.isPresent() ? round(mtta.getAsDouble()) : null,
                mttr.isPresent() ? round(mttr.getAsDouble()) : null);
    }

    private static double round(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
