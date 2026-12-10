package dev.galib.fleetpulse.incident;

import dev.galib.fleetpulse.device.Device;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class IncidentDtos {
    private IncidentDtos() {
    }

    public record IncidentView(long id, UUID deviceId, String deviceName, String deviceExternalId, String location,
                               IncidentType type, String errorCode, Severity severity, IncidentStatus status,
                               String title, Instant openedAt, Instant acknowledgedAt, String acknowledgedBy,
                               Instant resolvedAt, String resolvedBy, int escalationLevel, String assignedTo,
                               Instant nextEscalationAt) {

        public static IncidentView of(Incident i, Device d) {
            return new IncidentView(i.id, i.deviceId, d.name, d.externalId, d.location, i.type, i.errorCode,
                    i.severity, i.status, i.title, i.openedAt, i.acknowledgedAt, i.acknowledgedBy, i.resolvedAt,
                    i.resolvedBy, i.escalationLevel, EscalationPolicy.target(i.escalationLevel),
                    i.status == IncidentStatus.OPEN ? i.nextEscalationAt : null);
        }
    }

    public record EventView(Instant at, String kind, String actor, String message) {
        public static EventView of(IncidentEvent e) {
            return new EventView(e.at, e.kind, e.actor, e.message);
        }
    }

    public record IncidentDetail(IncidentView incident, List<EventView> timeline) {
    }

    public record NoteRequest(@Size(max = 400) String note) {
    }
}
