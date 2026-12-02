// PURPOSE: Request DTO for Super Admin PLC write commands.
package com.biopower.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class PlcCommandRequest {
    @NotNull
    private Long plantId;
    @NotNull
    private Long deviceId;
    @NotBlank
    private String equipment;
    private String status;
    private String commandId;
    private java.util.Map<String, Object> payload;
}
