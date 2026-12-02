// PURPOSE: Versioned PLC payload schema plus generated MQTT JSON examples.
package com.biopower.dto.response;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class PlcPayloadConfigResponse {
    private Long deviceId;
    private String deviceUid;
    private String deviceKind;
    private String capability;
    private Long plantId;
    private Integer version;
    private boolean active;
    private JsonNode schemaJson;
    private JsonNode inboundExample;
    private JsonNode outboundExample;
    private List<Integer> versions;
    private LocalDateTime createdAt;
}
