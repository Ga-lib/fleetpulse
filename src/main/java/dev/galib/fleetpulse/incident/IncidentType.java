package dev.galib.fleetpulse.incident;

public enum IncidentType {
    /** The device stopped sending heartbeats. */
    HEARTBEAT_MISSED,
    /** The device is reporting a fault code. */
    DEVICE_FAULT
}
