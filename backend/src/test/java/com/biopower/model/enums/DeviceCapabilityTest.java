// PURPOSE: DeviceKind maps to IoT monitoring vs PLC control capability.
package com.biopower.model.enums;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeviceCapabilityTest {

    @Test
    void mapsKindsToIotOrPlc() {
        assertEquals(DeviceCapability.IOT, DeviceCapability.of(DeviceKind.IOT));
        assertEquals(DeviceCapability.IOT, DeviceCapability.of(DeviceKind.MQTT_GATEWAY));
        assertEquals(DeviceCapability.IOT, DeviceCapability.of(DeviceKind.ESP_HUB));
        assertEquals(DeviceCapability.PLC, DeviceCapability.of(DeviceKind.PLC));
        assertEquals(DeviceCapability.PLC, DeviceCapability.of(DeviceKind.PLC_GATEWAY));
        assertEquals(DeviceKind.PLC, DeviceCapability.registrationKind(DeviceCapability.PLC));
        assertEquals(DeviceKind.IOT, DeviceCapability.registrationKind(DeviceCapability.IOT));
    }
}
