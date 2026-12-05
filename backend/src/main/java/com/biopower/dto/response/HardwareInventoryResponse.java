package com.biopower.dto.response;

import com.biopower.model.entity.Device;
import com.biopower.model.entity.HardwareInventory;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.HardwareStatus;

import java.time.Instant;
import java.util.UUID;

public record HardwareInventoryResponse(

        Long id,
        String deviceUid,
        String chipId,
        String hardwareModel,

        DeviceCapability deviceType,
        HardwareStatus status,

        Long devicePk,
        UUID tenantId,
        Long plantId,
        String deviceName,

        Instant createdAt,
        Instant updatedAt,
        Instant assignedAt,
        Instant lastSeenAt,

        String qrContent

) {

    public static HardwareInventoryResponse from(
            HardwareInventory hardware
    ) {

        Device device = hardware.getDevice();

        return new HardwareInventoryResponse(

                hardware.getId(),
                hardware.getDeviceUid(),
                hardware.getChipId(),
                hardware.getHardwareModel(),

                hardware.getDeviceType(),
                hardware.getStatus(),

                device != null ? device.getId() : null,

                device != null ? device.getTenantId() : null,

                device != null ? device.getPlantId() : null,

                device != null ? device.getDeviceName() : null,

                hardware.getCreatedAt(),
                hardware.getUpdatedAt(),
                hardware.getAssignedAt(),
                hardware.getLastSeenAt(),

                hardware.getDeviceUid()
        );
    }
}
