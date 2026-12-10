package dev.galib.fleetpulse.incident;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Entity
@Table(name = "incidents")
public class Incident extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "tenant_id")
    public String tenantId;

    @Column(name = "device_id")
    public UUID deviceId;

    @Enumerated(EnumType.STRING)
    public IncidentType type;

    @Column(name = "error_code")
    public String errorCode;

    @Enumerated(EnumType.STRING)
    public Severity severity;

    @Enumerated(EnumType.STRING)
    public IncidentStatus status;

    public String title;

    @Column(name = "opened_at")
    public Instant openedAt;

    @Column(name = "acknowledged_at")
    public Instant acknowledgedAt;

    @Column(name = "acknowledged_by")
    public String acknowledgedBy;

    @Column(name = "resolved_at")
    public Instant resolvedAt;

    @Column(name = "resolved_by")
    public String resolvedBy;

    @Column(name = "escalation_level")
    public int escalationLevel;

    @Column(name = "next_escalation_at")
    public Instant nextEscalationAt;

    @Version
    public long version;

    public boolean isActive() {
        return status != IncidentStatus.RESOLVED;
    }

    public static Optional<Incident> findInTenant(String tenantId, long id) {
        return find("tenantId = ?1 and id = ?2", tenantId, id).firstResultOptional();
    }

    /** Active incidents of one type on one device (used to avoid opening duplicates). */
    public static List<Incident> activeFor(UUID deviceId, IncidentType type) {
        return list("deviceId = ?1 and type = ?2 and status <> ?3", deviceId, type, IncidentStatus.RESOLVED);
    }

    /** Open (unacknowledged) incidents whose acknowledgement deadline has passed. */
    public static List<Incident> dueForEscalation(Instant now) {
        return list("status = ?1 and nextEscalationAt <= ?2", IncidentStatus.OPEN, now);
    }
}
