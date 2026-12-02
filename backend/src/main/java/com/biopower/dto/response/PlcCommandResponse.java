// PURPOSE: Response DTO for a PLC command attempt (publish result, not reported status).
package com.biopower.dto.response;

import com.biopower.model.enums.PlcCommandState;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class PlcCommandResponse {
    private Long commandId;
    private Long equipmentId;
    private Long plantId;
    private Long deviceId;
    private String deviceUid;
    private String equipment;
    private String requestedStatus;
    private String reportedStatus;
    private PlcCommandState commandState;
    private String messageId;
    private String writeTopic;
    private boolean published;
    private String publishError;
    private LocalDateTime createdAt;
}
