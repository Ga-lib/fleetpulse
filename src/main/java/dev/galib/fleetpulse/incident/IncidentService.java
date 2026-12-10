package dev.galib.fleetpulse.incident;

import dev.galib.fleetpulse.common.ApiException;
import dev.galib.fleetpulse.common.AppClock;
import dev.galib.fleetpulse.common.Validation;
import dev.galib.fleetpulse.device.Device;
import dev.galib.fleetpulse.incident.IncidentDtos.EventView;
import dev.galib.fleetpulse.incident.IncidentDtos.IncidentDetail;
import dev.galib.fleetpulse.incident.IncidentDtos.IncidentView;
import dev.galib.fleetpulse.incident.IncidentDtos.NoteRequest;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@ApplicationScoped
public class IncidentService {
    public static final String SYSTEM = "system";

    private final AppClock clock;
    private final EscalationPolicy policy;
    private final Validation validation;
    private final MeterRegistry metrics;

    public IncidentService(AppClock clock, EscalationPolicy policy, Validation validation, MeterRegistry metrics) {
        this.clock = clock;
        this.policy = policy;
        this.validation = validation;
        this.metrics = metrics;
    }

    // ---------- opened and closed by the system ----------

    /** Opens an incident unless the same problem is already active on this device. Joins the caller's transaction. */
    @Transactional(Transactional.TxType.MANDATORY)
    public void openIfNew(Device device, IncidentType type, String errorCode, Severity severity, String title) {
        boolean duplicate = Incident.activeFor(device.id, type).stream()
                .anyMatch(i -> type != IncidentType.DEVICE_FAULT || i.errorCode.equals(errorCode));
        if (duplicate) {
            return;
        }
        Instant now = clock.now();
        Incident i = new Incident();
        i.tenantId = device.tenantId;
        i.deviceId = device.id;
        i.type = type;
        i.errorCode = errorCode;
        i.severity = severity;
        i.status = IncidentStatus.OPEN;
        i.title = title;
        i.openedAt = now;
        i.escalationLevel = 1;
        i.nextEscalationAt = now.plus(policy.ackTimeout(severity));
        i.persist();
        event(i, now, "OPENED", SYSTEM, severity + " " + title + ". Assigned to " + EscalationPolicy.target(1) + ".");
        metrics.counter("fleetpulse.incidents.opened", "type", type.name(), "severity", severity.name()).increment();
    }

    /** Resolves active incidents of one type when the device recovers by itself. */
    @Transactional(Transactional.TxType.MANDATORY)
    public void autoResolve(Device device, IncidentType type, String reason) {
        Instant now = clock.now();
        for (Incident i : Incident.activeFor(device.id, type)) {
            i.status = IncidentStatus.RESOLVED;
            i.resolvedAt = now;
            i.resolvedBy = SYSTEM;
            i.nextEscalationAt = null;
            event(i, now, "AUTO_RESOLVED", SYSTEM, reason);
        }
    }

    /** Moves every overdue, unacknowledged incident up one level. Returns how many escalated. */
    @Transactional
    public int escalateDue() {
        Instant now = clock.now();
        int escalated = 0;
        for (Incident i : Incident.dueForEscalation(now)) {
            if (i.escalationLevel >= EscalationPolicy.MAX_LEVEL) {
                i.nextEscalationAt = null;
                event(i, now, "ESCALATION_EXHAUSTED", SYSTEM,
                        "Still unacknowledged at the highest level (" + EscalationPolicy.target(i.escalationLevel) + ").");
                continue;
            }
            i.escalationLevel++;
            i.nextEscalationAt = now.plus(policy.ackTimeout(i.severity));
            event(i, now, "ESCALATED", SYSTEM, "Not acknowledged in time. Escalated to "
                    + EscalationPolicy.target(i.escalationLevel) + ".");
            metrics.counter("fleetpulse.incidents.escalated", "severity", i.severity.name()).increment();
            escalated++;
        }
        return escalated;
    }

    // ---------- operator actions ----------

    @Transactional
    public IncidentDetail acknowledge(String tenantId, long id, String actor, NoteRequest req) {
        validation.check(req == null ? new NoteRequest(null) : req);
        Incident i = find(tenantId, id);
        if (i.status != IncidentStatus.OPEN) {
            throw ApiException.conflict("INVALID_TRANSITION", "Only an OPEN incident can be acknowledged (it is "
                    + i.status + ").");
        }
        Instant now = clock.now();
        i.status = IncidentStatus.ACKNOWLEDGED;
        i.acknowledgedAt = now;
        i.acknowledgedBy = actor;
        i.nextEscalationAt = null;
        event(i, now, "ACKNOWLEDGED", actor, withNote("Acknowledged", req));
        return detail(i);
    }

    @Transactional
    public IncidentDetail resolve(String tenantId, long id, String actor, NoteRequest req) {
        validation.check(req == null ? new NoteRequest(null) : req);
        Incident i = find(tenantId, id);
        if (i.status == IncidentStatus.RESOLVED) {
            throw ApiException.conflict("INVALID_TRANSITION", "This incident is already resolved.");
        }
        Instant now = clock.now();
        if (i.acknowledgedAt == null) {
            i.acknowledgedAt = now;
            i.acknowledgedBy = actor;
        }
        i.status = IncidentStatus.RESOLVED;
        i.resolvedAt = now;
        i.resolvedBy = actor;
        i.nextEscalationAt = null;
        event(i, now, "RESOLVED", actor, withNote("Resolved", req));
        return detail(i);
    }

    // ---------- reads (always scoped to one tenant) ----------

    public List<IncidentView> list(String tenantId, IncidentStatus status, boolean activeOnly, int limit) {
        String q = "tenantId = ?1";
        List<Incident> found;
        if (status != null) {
            found = Incident.find(q + " and status = ?2 order by openedAt desc", tenantId, status).page(0, limit).list();
        } else if (activeOnly) {
            found = Incident.find(q + " and status <> ?2 order by severity, openedAt", tenantId, IncidentStatus.RESOLVED)
                    .page(0, limit).list();
        } else {
            found = Incident.find(q + " order by openedAt desc", tenantId).page(0, limit).list();
        }
        return views(found);
    }

    public IncidentDetail get(String tenantId, long id) {
        return detail(find(tenantId, id));
    }

    private Incident find(String tenantId, long id) {
        return Incident.findInTenant(tenantId, id).orElseThrow(() -> ApiException.notFound("Incident not found."));
    }

    private IncidentDetail detail(Incident i) {
        Device d = Device.findById(i.deviceId);
        List<EventView> events = IncidentEvent.timeline(i.id).stream().map(EventView::of).toList();
        return new IncidentDetail(IncidentView.of(i, d), events);
    }

    private List<IncidentView> views(List<Incident> incidents) {
        if (incidents.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = incidents.stream().map(i -> i.deviceId).distinct().toList();
        Map<UUID, Device> devices = Device.<Device>list("id in ?1", ids).stream()
                .collect(Collectors.toMap(d -> d.id, Function.identity()));
        return incidents.stream().map(i -> IncidentView.of(i, devices.get(i.deviceId))).toList();
    }

    private static String withNote(String action, NoteRequest req) {
        return req == null || req.note() == null || req.note().isBlank() ? action + "." : action + ": " + req.note().trim();
    }

    private static void event(Incident i, Instant at, String kind, String actor, String message) {
        IncidentEvent e = new IncidentEvent();
        e.incidentId = i.id;
        e.at = at;
        e.kind = kind;
        e.actor = actor;
        e.message = message.length() > 500 ? message.substring(0, 500) : message;
        e.persist();
    }
}
