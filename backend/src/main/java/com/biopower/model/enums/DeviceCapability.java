// PURPOSE: High-level MQTT device role: monitoring-only IoT vs PLC control.
package com.biopower.model.enums;

public enum DeviceCapability {
    IOT,
    PLC;

    public static DeviceCapability of(DeviceKind kind) {
        if (kind == null) {
            return IOT;
        }
        return switch (kind) {
            case PLC, PLC_GATEWAY -> PLC;
            default -> IOT;
        };
    }

    public static DeviceKind registrationKind(DeviceCapability capability) {
        return capability == PLC ? DeviceKind.PLC : DeviceKind.IOT;
    }
}
