package dev.galib.fleetpulse.incident;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;

/** One entry in an incident's timeline. Entries are only ever added, never changed. */
@Entity
@Table(name = "incident_events")
public class IncidentEvent extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "incident_id")
    public Long incidentId;

    public Instant at;
    public String kind;
    public String actor;
    public String message;

    public static List<IncidentEvent> timeline(long incidentId) {
        return list("incidentId = ?1 order by at, id", incidentId);
    }
}
