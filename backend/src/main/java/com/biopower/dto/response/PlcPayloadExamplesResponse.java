// PURPOSE: Dedicated PLC protocol examples — never IoT readings payloads.
package com.biopower.dto.response;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Data;

import java.util.Map;

@Data
@Builder
public class PlcPayloadExamplesResponse {
    private String protocol;
    private String schemaVersion;
    private String note;
    private Map<String, String> topics;
    private JsonNode discovery;
    private JsonNode telemetry;
    private JsonNode command;
    private JsonNode commandResult;
}
