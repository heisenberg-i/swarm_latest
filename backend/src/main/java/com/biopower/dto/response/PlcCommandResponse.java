// PURPOSE: Response DTO for a PLC command attempt (publish/result, not optimistic equipment state).
package com.biopower.dto.response;

import com.biopower.model.enums.PlcCommandState;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class PlcCommandResponse {
    private Long commandId;
    private Long id;
    private Long equipmentId;
    private Long plantId;
    private Long deviceId;
    private String deviceUid;
    private String equipment;
    private String operationId;
    private String requestedStatus;
    private String reportedStatus;
    private String controlMode;
    private PlcCommandState commandState;
    private String messageId;
    private String writeTopic;
    private boolean published;
    private String publishError;
    private String errorCode;
    private String errorMessage;
    private JsonNode parameters;
    private JsonNode resultPayload;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    private LocalDateTime acceptedAt;
    private LocalDateTime executedAt;
    private LocalDateTime acknowledgedAt;
}
