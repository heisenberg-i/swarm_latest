// PURPOSE: Request DTO for authorized PLC operation commands.
package com.biopower.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Map;

@Data
public class PlcCommandRequest {
    @NotNull
    private Long plantId;
    @NotNull
    private Long deviceId;
    @NotBlank
    private String equipment;
    /** Legacy field; preferred: operationId. */
    private String status;
    /** Legacy alias for operationId. */
    private String commandId;
    /** Advertised operation id from DISCOVERY. */
    private String operationId;
    private Map<String, Object> parameters;
    /** Legacy alias for parameters. */
    private Map<String, Object> payload;
    /** Optional client hint; server enforces its own expiry window. */
    private Integer expirySeconds;
}
