// PURPOSE: Authorize and publish PLC operations advertised by discovery; never invent capabilities.
package com.biopower.service;

import com.biopower.dto.request.PlcCommandRequest;
import com.biopower.dto.response.PlcCommandResponse;
import com.biopower.dto.response.PlcEquipmentResponse;
import com.biopower.dto.response.PlcPayloadExamplesResponse;
import com.biopower.exception.BadRequestException;
import com.biopower.exception.ResourceNotFoundException;
import com.biopower.model.entity.Device;
import com.biopower.model.entity.Plant;
import com.biopower.model.entity.PlcCommand;
import com.biopower.model.entity.PlcEquipment;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.DeviceKind;
import com.biopower.model.enums.PlcCommandState;
import com.biopower.mqtt.MqttBrokerProperties;
import com.biopower.mqtt.MqttCommandPublisher;
import com.biopower.plc.PlcProtocolService;
import com.biopower.repository.DeviceRepository;
import com.biopower.repository.PlantRepository;
import com.biopower.repository.PlcCommandRepository;
import com.biopower.repository.PlcEquipmentRepository;
import com.biopower.security.UserPrincipal;
import com.biopower.util.PlcPayloadFields;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlcCommandService {

    private static final int DEFAULT_EXPIRY_SECONDS = 30;

    private final PlantAccessService plantAccessService;
    private final PlantRepository plantRepository;
    private final DeviceRepository deviceRepository;
    private final PlcEquipmentRepository plcEquipmentRepository;
    private final PlcCommandRepository plcCommandRepository;
    private final MqttCommandPublisher mqttCommandPublisher;
    private final MqttBrokerProperties mqttBrokerProperties;
    private final PlcProtocolService plcProtocolService;
    private final DevicePayloadConfigService devicePayloadConfigService;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public List<PlcEquipmentResponse> listEquipment(UserPrincipal principal, Long plantId) {
        assertSuperAdmin(principal);
        List<Long> accessible = plantAccessService.resolveAccessiblePlantIds(principal);
        List<Long> plantIds = plantId == null ? accessible
                : (accessible.contains(plantId) ? List.of(plantId) : List.of());
        if (plantIds.isEmpty()) {
            return List.of();
        }
        expireOverdueCommands();
        return plcEquipmentRepository.findByPlantIdInOrderByPlantIdAscEquipmentAsc(plantIds).stream()
                .filter(row -> plantIsPlcEnabled(row.getPlantId()))
                .map(this::toEquipmentResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PlcEquipmentResponse getEquipment(UserPrincipal principal, Long id) {
        assertSuperAdmin(principal);
        PlcEquipment row = plcEquipmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PLC equipment not found: " + id));
        plantAccessService.assertCanAccessPlant(principal, row.getPlantId());
        if (!plantIsPlcEnabled(row.getPlantId())) {
            throw new AccessDeniedException("PLC is disabled for this plant");
        }
        return toEquipmentResponse(row);
    }

    @Transactional(readOnly = true)
    public List<PlcCommandResponse> listCommands(UserPrincipal principal, Long plantId, Long deviceId,
                                                 String equipment, Integer limit) {
        assertSuperAdmin(principal);
        expireOverdueCommands();
        int max = limit == null ? 20 : Math.min(Math.max(limit, 1), 100);
        List<PlcCommand> rows;
        if (deviceId != null && equipment != null && !equipment.isBlank()) {
            String eq = PlcPayloadFields.normalizeEquipment(equipment);
            Device device = deviceRepository.findById(deviceId)
                    .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
            plantAccessService.assertCanAccessDevice(principal, device);
            rows = plcCommandRepository.findTop20ByDeviceIdAndEquipmentOrderByCreatedAtDesc(deviceId, eq);
        } else if (plantId != null) {
            plantAccessService.assertCanAccessPlant(principal, plantId);
            rows = plcCommandRepository.findByPlantIdOrderByCreatedAtDesc(plantId);
        } else {
            return List.of();
        }
        return rows.stream().limit(max).map(this::toCommandResponse).toList();
    }

    @Transactional(readOnly = true)
    public PlcPayloadExamplesResponse payloadExamples(UserPrincipal principal, Long deviceId) {
        assertSuperAdmin(principal);
        Device device = deviceRepository.findById(deviceId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
        plantAccessService.assertCanAccessDevice(principal, device);
        assertPlcControlAllowed(device);
        String readTopic = "swarm/v1/{tenantId}/" + device.getPlantId() + "/" + device.getDeviceUid() + "/plc";
        String writeTopic = PlcIngestService.writeTopic(
                mqttBrokerProperties.getPlcWriteTopicTemplate(),
                device.getTenantId(),
                device.getPlantId(),
                device.getDeviceUid());
        return PlcPayloadExamplesResponse.builder()
                .protocol("PLC")
                .schemaVersion(PlcProtocolService.PROTOCOL_V2)
                .note("PLC protocol examples only. Not IoT readings payloads. Equipment is discovered from DISCOVERY.")
                .topics(Map.of(
                        "inbound", readTopic,
                        "outboundCommand", writeTopic))
                .discovery(plcProtocolService.discoveryExample(device.getDeviceUid(), device.getPlantId()))
                .telemetry(plcProtocolService.telemetryExample(device.getDeviceUid(), device.getPlantId()))
                .command(plcProtocolService.commandExample(device.getDeviceUid(), device.getPlantId()))
                .commandResult(plcProtocolService.commandResultExample(device.getDeviceUid(), device.getPlantId()))
                .build();
    }

    @Transactional
    public PlcCommandResponse sendCommand(PlcCommandRequest request, UserPrincipal principal) {
        assertSuperAdmin(principal);
        plantAccessService.assertCanAccessPlant(principal, request.getPlantId());
        Plant plant = plantRepository.findById(request.getPlantId())
                .orElseThrow(() -> new ResourceNotFoundException("Plant not found: " + request.getPlantId()));
        if (!plant.isPlcEnabled()) {
            throw new AccessDeniedException("PLC is disabled for this plant");
        }
        Device device = deviceRepository.findById(request.getDeviceId())
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + request.getDeviceId()));
        plantAccessService.assertCanAccessDevice(principal, device);
        if (!device.getPlantId().equals(plant.getPlantId())) {
            throw new AccessDeniedException("Device does not belong to this plant");
        }
        if (principal.getCompanyId() != null && device.getTenantId() != null
                && !principal.getCompanyId().equals(device.getTenantId())) {
            throw new AccessDeniedException("You do not have access to this device");
        }
        assertPlcControlAllowed(device);
        expireOverdueCommands();

        String equipment = PlcPayloadFields.normalizeEquipment(request.getEquipment());
        PlcEquipment row = plcEquipmentRepository.findByDeviceIdAndEquipment(device.getId(), equipment)
                .orElseThrow(() -> new BadRequestException(
                        "Unknown equipment '" + equipment + "'. Wait for PLC DISCOVERY or telemetry."));
        if (!row.isPresent()) {
            throw new BadRequestException("Equipment '" + equipment + "' is not present in the latest FULL inventory");
        }

        String operationId = firstNonBlank(request.getOperationId(), request.getCommandId(), request.getStatus());
        if (operationId == null || operationId.isBlank()) {
            throw new BadRequestException("operationId is required");
        }
        Map<String, Object> parameters = request.getParameters() != null
                ? request.getParameters()
                : (request.getPayload() != null ? request.getPayload() : Map.of());

        JsonNode operation = plcProtocolService.findOperation(row.getCapabilities(), operationId);
        if (operation != null) {
            plcProtocolService.validateOperationParameters(operation, parameters);
        } else if (row.getCapabilities() != null
                && row.getCapabilities().has("supportedOperations")
                && row.getCapabilities().get("supportedOperations").isArray()
                && !row.getCapabilities().get("supportedOperations").isEmpty()) {
            throw new BadRequestException("Unsupported operation '" + operationId + "' for equipment " + equipment);
        }
        // Legacy path: no advertised operations yet — allow status/command for compatibility.

        String requestedStatus = PlcPayloadFields.normalizeStatus(
                request.getStatus() != null && !request.getStatus().isBlank()
                        ? request.getStatus()
                        : operationId);

        String messageId = "cmd-" + UUID.randomUUID();
        LocalDateTime now = LocalDateTime.now();
        int expirySeconds = request.getExpirySeconds() == null
                ? DEFAULT_EXPIRY_SECONDS
                : Math.min(Math.max(request.getExpirySeconds(), 5), 300);
        LocalDateTime expiresAt = now.plusSeconds(expirySeconds);

        String topic = PlcIngestService.writeTopic(
                mqttBrokerProperties.getPlcWriteTopicTemplate(),
                device.getTenantId(),
                device.getPlantId(),
                device.getDeviceUid());
        String payload = buildPayload(device, equipment, operationId, requestedStatus, messageId,
                parameters, expiresAt);
        String excerpt = payload.length() > 512 ? payload.substring(0, 512) : payload;

        JsonNode parametersNode = objectMapper.valueToTree(parameters);
        PlcCommand command = plcCommandRepository.save(PlcCommand.builder()
                .tenantId(device.getTenantId())
                .plantId(device.getPlantId())
                .deviceId(device.getId())
                .equipment(equipment)
                .operationId(operationId)
                .requestedStatus(requestedStatus)
                .parameters(parametersNode)
                .commandState(PlcCommandState.SUBMITTED)
                .messageId(messageId)
                .writeTopic(topic)
                .payloadExcerpt(excerpt)
                .requestedBy(principal.getId())
                .expiresAt(expiresAt)
                .build());

        row.setPendingStatus(requestedStatus);
        row.setPendingCommandId(command.getId());
        row.setPendingSince(now);
        row.setLastCommandError(null);
        plcEquipmentRepository.save(row);

        MqttCommandPublisher.Result publish = mqttCommandPublisher.publish(topic, payload);
        if (publish.published()) {
            command.setCommandState(PlcCommandState.PUBLISHED);
            command.setPublishedAt(LocalDateTime.now());
            command.setPublishError(null);
        } else {
            command.setCommandState(PlcCommandState.PUBLISH_FAILED);
            command.setPublishError(trimError(publish.error()));
            row.setLastCommandError(trimError(publish.error()));
            plcEquipmentRepository.save(row);
        }
        plcCommandRepository.save(command);
        try {
            devicePayloadConfigService.log(device, "OUT", topic, objectMapper.readTree(payload),
                    publish.published(), publish.error(), row.getConfigVersion());
        } catch (Exception ignored) {
            // Diagnostic log must not fail the command.
        }

        return toCommandResponse(command, row, device);
    }

    @Transactional
    public void expireOverdueCommands() {
        LocalDateTime now = LocalDateTime.now();
        for (PlcCommand cmd : plcCommandRepository.findAll()) {
            if (cmd.getExpiresAt() == null || cmd.getTimedOutAt() != null) {
                continue;
            }
            if (!List.of(PlcCommandState.SUBMITTED, PlcCommandState.PUBLISHED, PlcCommandState.ACCEPTED)
                    .contains(cmd.getCommandState())) {
                continue;
            }
            if (cmd.getExpiresAt().isBefore(now)) {
                cmd.setCommandState(PlcCommandState.TIMED_OUT);
                cmd.setTimedOutAt(now);
                plcCommandRepository.save(cmd);
                plcEquipmentRepository.findByDeviceIdAndEquipment(cmd.getDeviceId(), cmd.getEquipment())
                        .ifPresent(row -> {
                            if (cmd.getId().equals(row.getPendingCommandId())) {
                                row.setPendingStatus(null);
                                row.setPendingCommandId(null);
                                row.setPendingSince(null);
                                row.setLastCommandError("Command timed out");
                                plcEquipmentRepository.save(row);
                            }
                        });
            }
        }
    }

    private String buildPayload(Device device, String equipment, String operationId, String status,
                                String messageId, Map<String, Object> parameters, LocalDateTime expiresAt) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("schemaVersion", PlcProtocolService.PROTOCOL_V2);
        root.put("messageType", "COMMAND");
        root.put("deviceId", device.getDeviceUid());
        root.put("plantId", device.getPlantId());
        if (device.getTenantId() != null) {
            root.put("tenantId", device.getTenantId().toString());
        }
        root.put("messageId", messageId);
        root.put("timestamp", DateTimeFormatter.ISO_INSTANT.format(java.time.Instant.now().atOffset(ZoneOffset.UTC)));
        root.put("expiresAt", DateTimeFormatter.ISO_INSTANT.format(expiresAt.toInstant(ZoneOffset.UTC)));
        root.put("equipmentId", equipment);
        // Legacy-compatible fields for older gateways
        root.put("equipment", equipment);
        root.put("commandId", operationId);
        root.put("status", status);
        ObjectNode operation = root.putObject("operation");
        operation.put("id", operationId);
        ObjectNode opParams = operation.putObject("parameters");
        if (parameters != null) {
            parameters.forEach((key, value) -> opParams.set(key, objectMapper.valueToTree(value)));
            parameters.forEach((key, value) -> root.set(key, objectMapper.valueToTree(value)));
        }
        return root.toString();
    }

    private void assertPlcControlAllowed(Device device) {
        DeviceKind kind = device.getDeviceKind();
        if (kind == DeviceKind.IOT || kind == DeviceKind.MQTT_GATEWAY || kind == DeviceKind.REST_GATEWAY
                || kind == DeviceKind.MANUAL) {
            throw new AccessDeniedException("IoT devices do not support PLC control commands");
        }
        if (DeviceCapability.of(kind) != DeviceCapability.PLC && kind != DeviceKind.ESP_HUB) {
            throw new AccessDeniedException("Device is not registered for PLC control");
        }
    }

    private boolean plantIsPlcEnabled(Long plantId) {
        return plantRepository.findById(plantId).map(Plant::isPlcEnabled).orElse(false);
    }

    private PlcEquipmentResponse toEquipmentResponse(PlcEquipment row) {
        Plant plant = plantRepository.findById(row.getPlantId()).orElse(null);
        Device device = deviceRepository.findById(row.getDeviceId()).orElse(null);
        List<Map<String, Object>> operations = new ArrayList<>();
        JsonNode caps = row.getCapabilities();
        JsonNode opsNode = caps != null ? caps.get("supportedOperations") : null;
        if (opsNode != null && opsNode.isArray()) {
            for (JsonNode op : opsNode) {
                Map<String, Object> map = new LinkedHashMap<>();
                map.put("id", text(op, "id"));
                map.put("label", text(op, "label") != null ? text(op, "label") : text(op, "id"));
                map.put("description", text(op, "description"));
                if (op.has("parameters")) {
                    map.put("parameters", objectMapper.convertValue(op.get("parameters"), List.class));
                } else {
                    map.put("parameters", List.of());
                }
                operations.add(map);
            }
        }
        return PlcEquipmentResponse.builder()
                .id(row.getId())
                .tenantId(row.getTenantId())
                .plantId(row.getPlantId())
                .plantName(plant != null ? plant.getPlantName() : null)
                .deviceId(row.getDeviceId())
                .deviceUid(device != null ? device.getDeviceUid() : null)
                .deviceName(device != null ? device.getDeviceName() : null)
                .deviceKind(device != null && device.getDeviceKind() != null ? device.getDeviceKind().name() : null)
                .capability(device == null ? null : DeviceCapability.of(device.getDeviceKind()).name())
                .equipment(row.getEquipment())
                .name(row.getName() != null ? row.getName() : row.getEquipment())
                .type(row.getEquipmentType())
                .equipmentType(row.getEquipmentType())
                .controlMode(row.getControlMode() != null ? row.getControlMode() : "UNKNOWN")
                .parameters(row.getParameters())
                .capabilities(row.getCapabilities())
                .acceptedParameters(row.getAcceptedParameters())
                .supportedOperations(operations)
                .commands(operations)
                .capabilityVersion(row.getCapabilityVersion())
                .inventoryVersion(row.getInventoryVersion())
                .configVersion(row.getConfigVersion())
                .present(row.isPresent())
                .reportedStatus(row.getReportedStatus() != null ? row.getReportedStatus() : "UNKNOWN")
                .status(row.getReportedStatus() != null ? row.getReportedStatus() : "UNKNOWN")
                .reportedAt(row.getReportedAt())
                .lastTelemetryAt(row.getLastTelemetryAt())
                .lastDiscoveryAt(row.getLastDiscoveryAt())
                .pendingStatus(row.getPendingStatus())
                .pendingCommandId(row.getPendingCommandId())
                .pendingSince(row.getPendingSince())
                .lastCommandError(row.getLastCommandError())
                .lastTopic(row.getLastTopic())
                .plcEnabled(plant != null && plant.isPlcEnabled())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    private PlcCommandResponse toCommandResponse(PlcCommand command) {
        Device device = deviceRepository.findById(command.getDeviceId()).orElse(null);
        PlcEquipment row = plcEquipmentRepository
                .findByDeviceIdAndEquipment(command.getDeviceId(), command.getEquipment())
                .orElse(null);
        return toCommandResponse(command, row, device);
    }

    private PlcCommandResponse toCommandResponse(PlcCommand command, PlcEquipment row, Device device) {
        return PlcCommandResponse.builder()
                .commandId(command.getId())
                .id(command.getId())
                .equipmentId(row != null ? row.getId() : null)
                .plantId(command.getPlantId())
                .deviceId(command.getDeviceId())
                .deviceUid(device != null ? device.getDeviceUid() : null)
                .equipment(command.getEquipment())
                .operationId(command.getOperationId())
                .requestedStatus(command.getRequestedStatus())
                .reportedStatus(row != null ? row.getReportedStatus() : null)
                .controlMode(row != null ? row.getControlMode() : null)
                .commandState(command.getCommandState())
                .messageId(command.getMessageId())
                .writeTopic(command.getWriteTopic())
                .published(command.getPublishedAt() != null)
                .publishError(command.getPublishError())
                .errorCode(command.getErrorCode())
                .errorMessage(command.getErrorMessage())
                .parameters(command.getParameters())
                .resultPayload(command.getResultPayload())
                .expiresAt(command.getExpiresAt())
                .createdAt(command.getCreatedAt())
                .acceptedAt(command.getAcceptedAt())
                .executedAt(command.getExecutedAt())
                .acknowledgedAt(command.getAcknowledgedAt())
                .build();
    }

    private void assertSuperAdmin(UserPrincipal principal) {
        if (!plantAccessService.isSuperAdmin(principal)) {
            throw new AccessDeniedException("Only Super Admin can access PLC management");
        }
        plantAccessService.assertPlantAppUser(principal);
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private static String text(JsonNode node, String field) {
        return node != null && node.has(field) && !node.get(field).isNull() ? node.get(field).asText() : null;
    }

    private static String trimError(String error) {
        if (error == null) {
            return null;
        }
        return error.length() > 512 ? error.substring(0, 512) : error;
    }
}
