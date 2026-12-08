// PURPOSE: Diagnostic MQTT message row for device configuration UI.
package com.biopower.dto.response;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class MqttMessageResponse {
    private Long id;
    private String direction;
    private String topic;
    private JsonNode payload;
    private boolean valid;
    private String errorDetail;
    private Integer configVersion;
    private LocalDateTime receivedAt;
}
