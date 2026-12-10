# Known issues

- The watchdog checks every reporting device in memory each sweep. Fine for thousands of devices; for much
  larger fleets, query by a stored "silent after" timestamp instead.
- Demo fleet state lives in memory and resets on restart (intended for the demo).
- Escalation records who is responsible at each level but does not send notifications (email, SMS, chat).
