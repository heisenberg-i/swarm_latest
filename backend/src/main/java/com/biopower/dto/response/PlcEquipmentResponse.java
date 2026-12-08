// PURPOSE: Discovered PLC equipment and live state for the Swarm PLC UI.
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
    private String name;
    private String type;
    private String equipmentType;
    private String controlMode;
    private JsonNode parameters;
    private JsonNode capabilities;
    private JsonNode acceptedParameters;
    private List<Map<String, Object>> supportedOperations;
    private List<Map<String, Object>> commands;
    private Integer capabilityVersion;
    private Integer inventoryVersion;
    private Integer configVersion;
    private boolean present;
    private String reportedStatus;
    private String status;
    private LocalDateTime reportedAt;
    private LocalDateTime lastTelemetryAt;
    private LocalDateTime lastDiscoveryAt;
    private String pendingStatus;
    private Long pendingCommandId;
    private LocalDateTime pendingSince;
    private String lastCommandError;
    private String lastTopic;
    private boolean plcEnabled;
    private LocalDateTime updatedAt;
}
