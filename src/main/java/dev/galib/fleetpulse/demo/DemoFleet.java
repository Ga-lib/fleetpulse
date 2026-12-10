package dev.galib.fleetpulse.demo;

import dev.galib.fleetpulse.common.ApiException;
import dev.galib.fleetpulse.device.Device;
import dev.galib.fleetpulse.device.DeviceDtos.HeartbeatRequest;
import dev.galib.fleetpulse.device.HeartbeatService;
import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

/**
 * Pretends to be the seeded demo devices: sends their heartbeats through the real ingest path, and now
 * and then makes one go silent (an outage) or report a fault code for a while. Off in tests and production.
 */
@ApplicationScoped
public class DemoFleet {
    private static final Logger LOG = Logger.getLogger(DemoFleet.class);
    private static final String[] FAULTS = {"STOCK_LOW", "STOCK_LOW", "PRINTER", "NETWORK_DEGRADED", "DOOR_OPEN",
        "CASH_JAM", "TEMP_HIGH", "POWER_BACKUP", "TAMPER"};

    private final HeartbeatService heartbeats;
    private final boolean enabled;
    private final Random random = new Random();
    private final Map<UUID, State> states = new HashMap<>();
    private int tick;

    private static final class State {
        int silentTicks;
        String fault;
        int faultTicks;
    }

    public DemoFleet(HeartbeatService heartbeats, @ConfigProperty(name = "fleetpulse.demo.enabled") boolean enabled) {
        this.heartbeats = heartbeats;
        this.enabled = enabled;
    }

    @Scheduled(every = "{fleetpulse.demo.every}", delayed = "3s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void tick() {
        if (!enabled) {
            return;
        }
        tick++;
        List<Device> fleet = Device.list("order by externalId");
        for (Device d : fleet) {
            State s = states.computeIfAbsent(d.id, id -> new State());
            if (tick == 3) {
                script(d.externalId, s);
            }
            if (s.silentTicks > 0) {
                s.silentTicks--;
                continue;
            }
            // Random outages start only after the first few ticks, so every device has reported at least once.
            if (tick > 3 && s.faultTicks == 0 && random.nextDouble() < 0.006) {
                s.silentTicks = 6 + random.nextInt(35);
                continue;
            }
            if (s.faultTicks == 0 && random.nextDouble() < 0.010) {
                s.fault = FAULTS[random.nextInt(FAULTS.length)];
                s.faultTicks = 3 + random.nextInt(28);
            }
            String code = null;
            if (s.faultTicks > 0) {
                code = s.fault;
                s.faultTicks--;
            }
            send(d, code);
        }
    }

    /** A few fixed events shortly after start-up, so a fresh demo shows every kind of incident. */
    private static void script(String externalId, State s) {
        switch (externalId) {
            case "KS-FRM-01" -> s.silentTicks = 45;
            case "VM-SYL-001" -> s.silentTicks = 12;
            case "CR-CTG-001" -> {
                s.fault = "CASH_JAM";
                s.faultTicks = 40;
            }
            case "VM-DHK-002" -> {
                s.fault = "STOCK_LOW";
                s.faultTicks = 25;
            }
            default -> {
            }
        }
    }

    private void send(Device d, String code) {
        boolean cold = "VENDING".equals(d.kind);
        double base = cold ? 5.5 : 34.0;
        double temp = "TEMP_HIGH".equals(code) ? base + 14 : base + random.nextGaussian() * 0.8;
        try {
            heartbeats.receive(d.id, "demo-" + d.externalId,
                    new HeartbeatRequest(code, Math.round(temp * 10) / 10.0));
        } catch (ApiException e) {
            // Devices registered by users have their own tokens; the demo only drives the seeded fleet.
            LOG.debugf("Demo heartbeat skipped for %s: %s", d.externalId, e.code());
        }
    }
}
