package dev.galib.fleetpulse.device;

import dev.galib.fleetpulse.device.DeviceDtos.HeartbeatAck;
import dev.galib.fleetpulse.device.DeviceDtos.HeartbeatRequest;
import jakarta.annotation.security.PermitAll;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

/** Device-facing endpoint. Devices authenticate with their own token, not with an operator login. */
@Path("/ingest/v1/devices")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@PermitAll
@Tag(name = "Device ingest", description = "Endpoint the devices call (X-Device-Token header)")
public class IngestResource {
    private final HeartbeatService heartbeats;

    public IngestResource(HeartbeatService heartbeats) {
        this.heartbeats = heartbeats;
    }

    @POST
    @Path("/{id}/heartbeat")
    @Operation(summary = "Device heartbeat, optionally with a fault code and temperature")
    public HeartbeatAck heartbeat(@PathParam("id") UUID id, @HeaderParam("X-Device-Token") String token,
                                  HeartbeatRequest req) {
        return heartbeats.receive(id, token, req);
    }
}
