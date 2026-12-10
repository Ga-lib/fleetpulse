package dev.galib.fleetpulse.tenant;

import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/me")
@Produces(MediaType.APPLICATION_JSON)
@RolesAllowed("operator")
@Tag(name = "Account", description = "The signed-in operator")
public class MeResource {
    private final CurrentOperator operator;

    public MeResource(CurrentOperator operator) {
        this.operator = operator;
    }

    public record Me(String username, String displayName, String tenantId, String tenantName) {
    }

    @GET
    @Operation(summary = "Who am I, and which company do I work for")
    public Me me() {
        Tenant tenant = Tenant.findById(operator.tenantId());
        return new Me(operator.username(), operator.displayName(), tenant.id, tenant.name);
    }
}
