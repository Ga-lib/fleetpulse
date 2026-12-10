package dev.galib.fleetpulse.incident;

import dev.galib.fleetpulse.incident.IncidentDtos.IncidentDetail;
import dev.galib.fleetpulse.incident.IncidentDtos.IncidentView;
import dev.galib.fleetpulse.incident.IncidentDtos.NoteRequest;
import dev.galib.fleetpulse.tenant.CurrentOperator;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/incidents")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed("operator")
@Tag(name = "Incidents", description = "Detect, escalate, acknowledge and resolve device problems")
public class IncidentResource {
    private final IncidentService incidents;
    private final CurrentOperator operator;

    public IncidentResource(IncidentService incidents, CurrentOperator operator) {
        this.incidents = incidents;
        this.operator = operator;
    }

    @GET
    @Operation(summary = "Incidents. Default: active ones (open or acknowledged), most urgent first")
    public List<IncidentView> list(@QueryParam("status") IncidentStatus status,
                                   @QueryParam("active") @DefaultValue("true") boolean active,
                                   @QueryParam("limit") @DefaultValue("100") int limit) {
        return incidents.list(operator.tenantId(), status, active, Math.min(Math.max(limit, 1), 500));
    }

    @GET
    @Path("/{id}")
    @Operation(summary = "One incident with its full timeline")
    public IncidentDetail get(@PathParam("id") long id) {
        return incidents.get(operator.tenantId(), id);
    }

    @POST
    @Path("/{id}/acknowledge")
    @Operation(summary = "Take ownership of an open incident; stops escalation")
    public IncidentDetail acknowledge(@PathParam("id") long id, NoteRequest req) {
        return incidents.acknowledge(operator.tenantId(), id, operator.username(), req);
    }

    @POST
    @Path("/{id}/resolve")
    @Operation(summary = "Close an incident with an optional note")
    public IncidentDetail resolve(@PathParam("id") long id, NoteRequest req) {
        return incidents.resolve(operator.tenantId(), id, operator.username(), req);
    }
}
