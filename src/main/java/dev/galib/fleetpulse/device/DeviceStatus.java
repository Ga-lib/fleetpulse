package dev.galib.fleetpulse.device;

/** PENDING until the first heartbeat; DEGRADED while the device reports a fault code. */
public enum DeviceStatus {
    PENDING, ONLINE, DEGRADED, OFFLINE
}
