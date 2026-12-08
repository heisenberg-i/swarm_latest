// PURPOSE: HTTP API for Super Admin PLC discovery monitoring and operation commands.
package com.biopower.controller;

import com.biopower.dto.request.PlcCommandRequest;
import com.biopower.dto.response.ApiResponse;
import com.biopower.dto.response.MqttMessageResponse;
import com.biopower.dto.response.PlcCommandResponse;
import com.biopower.dto.response.PlcEquipmentResponse;
import com.biopower.dto.response.PlcPayloadConfigResponse;
import com.biopower.dto.response.PlcPayloadExamplesResponse;
import com.biopower.security.UserPrincipal;
import com.biopower.service.DevicePayloadConfigService;
import com.biopower.service.PlcCommandService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/plc")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
public class PlcController {

    private final PlcCommandService plcCommandService;
    private final DevicePayloadConfigService devicePayloadConfigService;

    @GetMapping("/equipment")
    public ResponseEntity<ApiResponse<List<PlcEquipmentResponse>>> listEquipment(
            @RequestParam(required = false) Long plantId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(plcCommandService.listEquipment(principal, plantId)));
    }

    @GetMapping("/equipment/{id}")
    public ResponseEntity<ApiResponse<PlcEquipmentResponse>> getEquipment(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(plcCommandService.getEquipment(principal, id)));
    }

    @GetMapping("/commands")
    public ResponseEntity<ApiResponse<List<PlcCommandResponse>>> listCommands(
            @RequestParam(required = false) Long plantId,
            @RequestParam(required = false) Long deviceId,
            @RequestParam(required = false) String equipment,
            @RequestParam(required = false) Integer limit,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                plcCommandService.listCommands(principal, plantId, deviceId, equipment, limit)));
    }

    @PostMapping("/commands")
    public ResponseEntity<ApiResponse<PlcCommandResponse>> sendCommand(
            @Valid @RequestBody PlcCommandRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        PlcCommandResponse result = plcCommandService.sendCommand(request, principal);
        String message = result.isPublished()
                ? "Command published. Reported status updates when the PLC sends COMMAND_RESULT or telemetry."
                : "Command stored but not published.";
        return ResponseEntity.ok(ApiResponse.success(message, result));
    }

    /**
     * Dedicated PLC protocol examples (DISCOVERY / TELEMETRY / COMMAND / COMMAND_RESULT).
     * Never returns IoT readings payloads.
     */
    @GetMapping("/devices/{deviceId}/payload-examples")
    public ResponseEntity<ApiResponse<PlcPayloadExamplesResponse>> payloadExamples(
            @PathVariable Long deviceId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(plcCommandService.payloadExamples(principal, deviceId)));
    }

    /**
     * Diagnostics only. Equipment inventory is discovery-driven; schema write APIs are removed.
     */
    @GetMapping("/devices/{deviceId}/payload-config")
    public ResponseEntity<ApiResponse<PlcPayloadConfigResponse>> getPayloadConfig(
            @PathVariable Long deviceId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(devicePayloadConfigService.getActive(principal, deviceId)));
    }

    @GetMapping("/devices/{deviceId}/mqtt-messages")
    public ResponseEntity<ApiResponse<List<MqttMessageResponse>>> mqttMessages(
            @PathVariable Long deviceId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(devicePayloadConfigService.recentMessages(principal, deviceId)));
    }
}
