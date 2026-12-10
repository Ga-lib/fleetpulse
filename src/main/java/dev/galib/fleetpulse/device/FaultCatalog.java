package dev.galib.fleetpulse.device;

import dev.galib.fleetpulse.incident.Severity;
import java.util.Map;

/** What each device fault code means and how urgent it is. Unknown codes are treated as P2. */
public final class FaultCatalog {

    public record Fault(Severity severity, String description) {
    }

    private static final Map<String, Fault> FAULTS = Map.of(
            "TAMPER", new Fault(Severity.P1, "Tamper alarm"),
            "POWER_BACKUP", new Fault(Severity.P1, "Mains power lost, running on backup battery"),
            "CASH_JAM", new Fault(Severity.P2, "Cash or coin mechanism jammed"),
            "DOOR_OPEN", new Fault(Severity.P2, "Service door open"),
            "TEMP_HIGH", new Fault(Severity.P2, "Temperature above the safe limit"),
            "NETWORK_DEGRADED", new Fault(Severity.P3, "Network link unstable"),
            "PRINTER", new Fault(Severity.P3, "Receipt printer fault"),
            "STOCK_LOW", new Fault(Severity.P3, "Stock or cash running low"));

    private FaultCatalog() {
    }

    public static Fault lookup(String code) {
        return FAULTS.getOrDefault(code, new Fault(Severity.P2, "Unknown fault code " + code));
    }
}
