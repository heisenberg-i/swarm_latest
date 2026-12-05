package com.biopower.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import lombok.Data;

import java.util.UUID;

@Data
public class HardwareAssignmentRequest {

    @NotBlank(message = "Device UID is required")
    @Size(max = 64)
    private String deviceUid;

    @NotNull(message = "Tenant is required")
    private UUID tenantId;

    @NotNull(message = "Plant is required")
    private Long plantId;

    @Size(max = 128)
    private String deviceName;
}
