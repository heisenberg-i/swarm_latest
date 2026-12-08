// PURPOSE: Shared validation for PLC-specific payload fields equipment and status.
package com.biopower.util;

import com.biopower.exception.BadRequestException;

import java.util.Locale;
import java.util.regex.Pattern;

public final class PlcPayloadFields {

    private static final Pattern EQUIPMENT = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$");
    private static final Pattern STATUS = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,31}$");

    private PlcPayloadFields() {
    }

    public static boolean present(String equipment, String status) {
        return equipment != null && !equipment.isBlank() && status != null && !status.isBlank();
    }

    public static String normalizeEquipment(String equipment) {
        if (equipment == null || equipment.isBlank()) {
            throw new BadRequestException("equipment is required");
        }
        String value = equipment.trim();
        if (!EQUIPMENT.matcher(value).matches()) {
            throw new BadRequestException("Invalid equipment value");
        }
        return value.toLowerCase(Locale.ROOT);
    }

    public static String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            throw new BadRequestException("status is required");
        }
        String value = status.trim();
        if (!STATUS.matcher(value).matches()) {
            throw new BadRequestException("Invalid status value");
        }
        return value.toUpperCase(Locale.ROOT);
    }
}
