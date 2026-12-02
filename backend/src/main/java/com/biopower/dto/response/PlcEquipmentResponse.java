// PURPOSE: Response DTO for persisted PLC equipment status shown in the Swarm app.
package com.biopower.dto.response;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Data
@Builder
public class PlcEquipmentResponse {
    private Long id;
    private UUID tenantId;
    private Long plantId;
    private String plantName;
    private Long deviceId;
    private String deviceUid;
    private String deviceName;
    private String deviceKind;
    private String capability;
    private String equipment;
    private JsonNode parameters;
    private List<Map<String, Object>> commands;
    private Integer configVersion;
    private String reportedStatus;
    private LocalDateTime reportedAt;
    private String pendingStatus;
    private Long pendingCommandId;
    private LocalDateTime pendingSince;
    private String lastCommandError;
    private String lastTopic;
    private boolean plcEnabled;
    private LocalDateTime updatedAt;
}
