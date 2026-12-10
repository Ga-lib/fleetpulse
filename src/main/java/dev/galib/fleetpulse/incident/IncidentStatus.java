package dev.galib.fleetpulse.incident;

/** OPEN -> ACKNOWLEDGED -> RESOLVED, or OPEN -> RESOLVED when the device recovers on its own. */
public enum IncidentStatus {
    OPEN, ACKNOWLEDGED, RESOLVED
}
