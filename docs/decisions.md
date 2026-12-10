# Design decisions

- **Explicit tenant column, not Hibernate discriminator multi-tenancy.** Every row carries `tenant_id` and
  every operator query filters on it. The background watchdog works across all tenants without switching
  context, and isolation is easy to read, review and test. Another tenant's data answers 404, never 403.
- **Two kinds of credentials.** Operators use HTTP Basic against a users table with bcrypt hashes (Quarkus
  Security JPA). Devices get a random token at registration, shown once, stored only as SHA-256 and compared
  in constant time. Unknown device and wrong token give the same answer, so device IDs cannot be probed.
- **One watchdog sweep for outages and escalation**, scheduled every 10 s. Silence is measured in heartbeat
  intervals (`missed-beats`), so each device can have its own interval.
- **Time from one clock bean.** Tests replace it, disable the scheduler and call the sweep directly, which makes
  threshold and escalation tests exact and fast.
- **Severity sets the acknowledgement deadline** (P1 2 min, P2 5 min, P3 15 min); each missed deadline moves the
  incident one level up the on-call ladder. Acknowledging stops escalation; resolving always records who and why.
- **Duplicate suppression:** one active incident per device and problem (per fault code for faults), so a noisy
  device cannot flood the queue.
- **Auto-resolve on recovery**, recorded as `system` on the timeline, and excluded from MTTA so the metric
  reflects human response time.
- **H2 in PostgreSQL mode for dev, tests and the demo; PostgreSQL in production.** The project runs with no
  external services; SQL is written to run on both.
