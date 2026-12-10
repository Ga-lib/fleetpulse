package dev.galib.fleetpulse.monitor;

import io.quarkus.scheduler.Scheduled;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.logging.Logger;

@ApplicationScoped
public class MonitorJob {
    private static final Logger LOG = Logger.getLogger(MonitorJob.class);
    private final MonitorService monitor;

    public MonitorJob(MonitorService monitor) {
        this.monitor = monitor;
    }

    @Scheduled(every = "{fleetpulse.sweep-every}", delayed = "5s", concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    void run() {
        MonitorService.SweepResult r = monitor.sweep();
        if (r.wentOffline() > 0 || r.escalated() > 0) {
            LOG.infof("Sweep: %d device(s) went offline, %d incident(s) escalated", r.wentOffline(), r.escalated());
        }
    }
}
