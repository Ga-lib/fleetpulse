package dev.galib.fleetpulse.device;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Entity
@Table(name = "devices")
public class Device extends PanacheEntityBase {
    @Id
    public UUID id;

    @Column(name = "tenant_id")
    public String tenantId;

    @Column(name = "external_id")
    public String externalId;

    public String name;
    public String kind;
    public String location;
    public boolean critical;

    @Column(name = "token_hash")
    public String tokenHash;

    @Column(name = "heartbeat_interval_sec")
    public int heartbeatIntervalSec;

    @Enumerated(EnumType.STRING)
    public DeviceStatus status;

    @Column(name = "last_seen_at")
    public Instant lastSeenAt;

    @Column(name = "last_error_code")
    public String lastErrorCode;

    @Column(name = "temperature_c")
    public Double temperatureC;

    @Column(name = "registered_at")
    public Instant registeredAt;

    /** The moment after which this device counts as silent (offline). */
    public Instant silentAfter(int missedBeats) {
        Instant from = lastSeenAt != null ? lastSeenAt : registeredAt;
        return from.plus(Duration.ofSeconds((long) heartbeatIntervalSec * missedBeats));
    }

    public static Optional<Device> findInTenant(String tenantId, UUID id) {
        return find("tenantId = ?1 and id = ?2", tenantId, id).firstResultOptional();
    }

    public static boolean externalIdTaken(String tenantId, String externalId) {
        return count("tenantId = ?1 and externalId = ?2", tenantId, externalId) > 0;
    }

    public static List<Device> listInTenant(String tenantId, DeviceStatus status) {
        return status == null
                ? list("tenantId = ?1 order by name", tenantId)
                : list("tenantId = ?1 and status = ?2 order by name", tenantId, status);
    }

    /** Devices that have reported at least once and are not already marked offline. */
    public static List<Device> reporting() {
        return list("status in ?1", List.of(DeviceStatus.ONLINE, DeviceStatus.DEGRADED));
    }
}
