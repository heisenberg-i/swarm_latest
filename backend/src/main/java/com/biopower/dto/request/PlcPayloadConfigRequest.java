// PURPOSE: Request body for versioned PLC MQTT payload schema.
package com.biopower.dto.request;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class PlcPayloadConfigRequest {
    @NotNull
    private JsonNode schemaJson;
}
