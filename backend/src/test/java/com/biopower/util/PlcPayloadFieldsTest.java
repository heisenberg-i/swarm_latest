// PURPOSE: Automated test covering SWARM PlcPayloadFields validation.
package com.biopower.util;

import com.biopower.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlcPayloadFieldsTest {

    @Test
    void normalizesEquipmentAndStatus() {
        assertEquals("motor", PlcPayloadFields.normalizeEquipment("Motor"));
        assertEquals("OFF", PlcPayloadFields.normalizeStatus("off"));
        assertTrue(PlcPayloadFields.present("motor", "ON"));
        assertFalse(PlcPayloadFields.present("motor", " "));
    }

    @Test
    void rejectsInvalidValues() {
        assertThrows(BadRequestException.class, () -> PlcPayloadFields.normalizeEquipment(""));
        assertThrows(BadRequestException.class, () -> PlcPayloadFields.normalizeEquipment("bad equipment"));
        assertThrows(BadRequestException.class, () -> PlcPayloadFields.normalizeStatus("on/off"));
    }
}
