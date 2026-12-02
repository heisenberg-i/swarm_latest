// PURPOSE: Request/response DTO for SWARM API payloads (PlantResponse).
package com.biopower.dto.response;

import com.biopower.model.enums.*;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Data
@Builder
public class PlantResponse {
    private Long plantId;
    private String plantName;
    private PlantType plantType;
    private String location;
    private Double capacity;
    private String feedstockType;
    private LocalDate installationDate;
    private PlantStatus status;
    private Integer activeNodes;
    private Integer activeAlerts;
    private Integer healthScore;
    private HealthStatus healthStatus;
    private List<String> enabledSensorTypes;
    private boolean hmiEnabled;
    private boolean plcEnabled;
    private UUID companyId;
    private String companyName;
    private LocalDateTime createdAt;
}
