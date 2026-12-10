package dev.galib.fleetpulse.device;

import dev.galib.fleetpulse.common.ApiException;
import dev.galib.fleetpulse.common.AppClock;
import dev.galib.fleetpulse.common.Validation;
import dev.galib.fleetpulse.device.DeviceDtos.RegisterDeviceRequest;
import dev.galib.fleetpulse.device.DeviceDtos.RegisteredDevice;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.util.List;
import java.util.UUID;

@ApplicationScoped
public class DeviceService {
    private final AppClock clock;
    private final Validation validation;

    public DeviceService(AppClock clock, Validation validation) {
        this.clock = clock;
        this.validation = validation;
    }

    @Transactional
    public RegisteredDevice register(String tenantId, RegisterDeviceRequest req) {
        validation.check(req);
        if (Device.externalIdTaken(tenantId, req.externalId())) {
            throw ApiException.conflict("DUPLICATE_DEVICE", "A device with this external ID is already registered.");
        }
        String token = DeviceTokens.newToken();
        Device d = new Device();
        d.id = UUID.randomUUID();
        d.tenantId = tenantId;
        d.externalId = req.externalId();
        d.name = req.name();
        d.kind = req.kind();
        d.location = req.location();
        d.critical = req.critical();
        d.heartbeatIntervalSec = req.heartbeatIntervalSec();
        d.tokenHash = DeviceTokens.hash(token);
        d.status = DeviceStatus.PENDING;
        d.registeredAt = clock.now();
        d.persist();
        return new RegisteredDevice(DeviceDtos.DeviceView.of(d), token);
    }

    public List<Device> list(String tenantId, DeviceStatus status) {
        return Device.listInTenant(tenantId, status);
    }

    /** Not found and "belongs to another tenant" look the same, so IDs from other companies leak nothing. */
    public Device get(String tenantId, UUID id) {
        return Device.findInTenant(tenantId, id).orElseThrow(() -> ApiException.notFound("Device not found."));
    }
}
