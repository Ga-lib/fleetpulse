package dev.galib.fleetpulse.device;

import dev.galib.fleetpulse.device.DeviceDtos.DeviceView;
import dev.galib.fleetpulse.device.DeviceDtos.RegisterDeviceRequest;
import dev.galib.fleetpulse.device.DeviceDtos.RegisteredDevice;
import dev.galib.fleetpulse.tenant.CurrentOperator;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.eclipse.microprofile.openapi.annotations.Operation;
import org.eclipse.microprofile.openapi.annotations.tags.Tag;

@Path("/api/v1/devices")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RolesAllowed("operator")
@Tag(name = "Devices", description = "Register and inspect your company's devices")
public class DeviceResource {
    private final DeviceService devices;
    private final CurrentOperator operator;

    public DeviceResource(DeviceService devices, CurrentOperator operator) {
        this.devices = devices;
        this.operator = operator;
    }

    @POST
    @Operation(summary = "Register a device. The response contains its heartbeat token, shown only this once")
    public Response register(RegisterDeviceRequest req) {
        RegisteredDevice created = devices.register(operator.tenantId(), req);
        return Response.created(URI.create("/api/v1/devices/" + created.device().id())).entity(created).build();
    }

    @GET
    @Operation(summary = "List your devices, optionally by status")
    public List<DeviceView> list(@QueryParam("status") DeviceStatus status) {
        return devices.list(operator.tenantId(), status).stream().map(DeviceView::of).toList();
    }

    @GET
    @Path("/{id}")
    @Operation(summary = "One device")
    public DeviceView get(@PathParam("id") UUID id) {
        return DeviceView.of(devices.get(operator.tenantId(), id));
    }
}
