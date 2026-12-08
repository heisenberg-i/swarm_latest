// PURPOSE: HTTP API for Super Admin Main Control (PLC enablement, IoT MQTT snapshot).
package com.biopower.controller;

import com.biopower.dto.request.HmiEnabledRequest;
import com.biopower.dto.response.ApiResponse;
import com.biopower.dto.response.MainControlResponse;
import com.biopower.dto.response.PlantResponse;
import com.biopower.security.UserPrincipal;
import com.biopower.service.MainControlService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/main-control")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class MainControlController {

    private final MainControlService mainControlService;

    @GetMapping
    public ResponseEntity<ApiResponse<MainControlResponse>> snapshot(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(mainControlService.snapshot(principal)));
    }

    @PatchMapping("/plants/{plantId}/plc")
    public ResponseEntity<ApiResponse<PlantResponse>> setPlcEnabled(
            @PathVariable Long plantId,
            @Valid @RequestBody HmiEnabledRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        boolean enabled = Boolean.TRUE.equals(request.getEnabled());
        return ResponseEntity.ok(ApiResponse.success(
                enabled ? "PLC enabled" : "PLC disabled. No shutdown command was sent to equipment.",
                mainControlService.setPlcEnabled(plantId, enabled, principal)));
    }
}
