// PURPOSE: HTTP API for Super Admin PLC management, schema config, and commands.
package com.biopower.controller;

import com.biopower.dto.request.PlcCommandRequest;
import com.biopower.dto.request.PlcPayloadConfigRequest;
import com.biopower.dto.response.ApiResponse;
import com.biopower.dto.response.MqttMessageResponse;
import com.biopower.dto.response.PlcCommandResponse;
import com.biopower.dto.response.PlcEquipmentResponse;
import com.biopower.dto.response.PlcPayloadConfigResponse;
import com.biopower.security.UserPrincipal;
import com.biopower.service.DevicePayloadConfigService;
import com.biopower.service.PlcCommandService;
import com.fasterxml.jackson.databind.JsonNode;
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

    @PostMapping("/commands")
    public ResponseEntity<ApiResponse<PlcCommandResponse>> sendCommand(
            @Valid @RequestBody PlcCommandRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        PlcCommandResponse result = plcCommandService.sendCommand(request, principal);
        String message = result.isPublished()
                ? "Command published. Reported status updates when the device sends telemetry."
                : "Command stored but not published.";
        return ResponseEntity.ok(ApiResponse.success(message, result));
    }

    @GetMapping("/devices/{deviceId}/payload-config")
    public ResponseEntity<ApiResponse<PlcPayloadConfigResponse>> getPayloadConfig(
            @PathVariable Long deviceId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(devicePayloadConfigService.getActive(principal, deviceId)));
    }

    @PutMapping("/devices/{deviceId}/payload-config")
    public ResponseEntity<ApiResponse<PlcPayloadConfigResponse>> savePayloadConfig(
            @PathVariable Long deviceId,
            @Valid @RequestBody PlcPayloadConfigRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(
                "Payload schema saved as a new version",
                devicePayloadConfigService.save(principal, deviceId, request)));
    }

    @PostMapping("/devices/{deviceId}/payload-preview")
    public ResponseEntity<ApiResponse<PlcPayloadConfigResponse>> previewPayload(
            @PathVariable Long deviceId,
            @RequestBody JsonNode schemaJson,
            @AuthenticationPrincipal UserPrincipal principal) {
        JsonNode schema = schemaJson != null && schemaJson.has("schemaJson")
                ? schemaJson.get("schemaJson")
                : schemaJson;
        return ResponseEntity.ok(ApiResponse.success(devicePayloadConfigService.preview(principal, deviceId, schema)));
    }

    @GetMapping("/devices/{deviceId}/mqtt-messages")
    public ResponseEntity<ApiResponse<List<MqttMessageResponse>>> mqttMessages(
            @PathVariable Long deviceId,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.success(devicePayloadConfigService.recentMessages(principal, deviceId)));
    }
}
