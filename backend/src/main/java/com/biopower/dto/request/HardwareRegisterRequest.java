package com.biopower.dto.request;

import com.biopower.model.enums.DeviceCapability;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import lombok.Data;

@Data
public class HardwareRegisterRequest {

    @NotNull(message = "Device type is required")
    private DeviceCapability deviceType;

    @Size(max = 32)
    private String chipId;

    @Size(max = 100)
    private String hardwareModel;
}
