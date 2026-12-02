// PURPOSE: Super Admin PLC writes reuse the existing MQTT broker and envelope fields.
package com.biopower.service;

import com.biopower.dto.request.PlcCommandRequest;
import com.biopower.dto.response.PlcCommandResponse;
import com.biopower.dto.response.PlcEquipmentResponse;
import com.biopower.exception.BadRequestException;
import com.biopower.exception.ResourceNotFoundException;
import com.biopower.model.entity.Device;
import com.biopower.model.entity.DevicePayloadConfig;
import com.biopower.model.entity.Plant;
import com.biopower.model.entity.PlcCommand;
import com.biopower.model.entity.PlcEquipment;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.DeviceKind;
import com.biopower.model.enums.PlcCommandState;
import com.biopower.mqtt.MqttBrokerProperties;
import com.biopower.mqtt.MqttCommandPublisher;
import com.biopower.plc.PlcSchema;
import com.biopower.plc.PlcSchemaService;
import com.biopower.repository.DevicePayloadConfigRepository;
import com.biopower.repository.DeviceRepository;
import com.biopower.repository.PlantRepository;
import com.biopower.repository.PlcCommandRepository;
import com.biopower.repository.PlcEquipmentRepository;
import com.biopower.security.UserPrincipal;
import com.biopower.util.PlcPayloadFields;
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
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlcCommandService {

    private final PlantAccessService plantAccessService;
    private final PlantRepository plantRepository;
    private final DeviceRepository deviceRepository;
    private final PlcEquipmentRepository plcEquipmentRepository;
    private final PlcCommandRepository plcCommandRepository;
    private final MqttCommandPublisher mqttCommandPublisher;
    private final MqttBrokerProperties mqttBrokerProperties;
    private final DevicePayloadConfigRepository payloadConfigRepository;
    private final PlcSchemaService plcSchemaService;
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
        java.util.LinkedHashMap<String, PlcEquipmentResponse> byKey = new java.util.LinkedHashMap<>();
        plcEquipmentRepository.findByPlantIdInOrderByPlantIdAscEquipmentAsc(plantIds).stream()
                .filter(row -> plantIsPlcEnabled(row.getPlantId()))
                .map(this::toEquipmentResponse)
                .forEach(row -> byKey.put(row.getDeviceId() + ":" + row.getEquipment(), row));
        for (Long id : plantIds) {
            if (!plantIsPlcEnabled(id)) {
                continue;
            }
            for (Device device : deviceRepository.findByPlantId(id)) {
                if (DeviceCapability.of(device.getDeviceKind()) != DeviceCapability.PLC
                        && device.getDeviceKind() != DeviceKind.ESP_HUB) {
                    continue;
                }
                DevicePayloadConfig config = payloadConfigRepository
                        .findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(device.getId())
                        .orElse(null);
                if (config == null) {
                    continue;
                }
                PlcSchema schema = plcSchemaService.parse(config.getSchemaJson());
                if (schema.getEquipment() == null) {
                    continue;
                }
                for (PlcSchema.Equipment eq : schema.getEquipment()) {
                    String key = device.getId() + ":" + eq.getId();
                    if (!byKey.containsKey(key)) {
                        byKey.put(key, toEquipmentResponse(PlcEquipment.builder()
                                .tenantId(device.getTenantId())
                                .plantId(device.getPlantId())
                                .deviceId(device.getId())
                                .equipment(eq.getId())
                                .configVersion(config.getVersion())
                                .build()));
                    }
                }
            }
        }
        return List.copyOf(byKey.values());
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
        String equipment = PlcPayloadFields.normalizeEquipment(request.getEquipment());
        DevicePayloadConfig config = payloadConfigRepository
                .findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(device.getId())
                .orElse(null);
        PlcSchema schema = config == null ? null : plcSchemaService.parse(config.getSchemaJson());
        String status;
        String commandId = request.getCommandId();
        if (schema != null && schema.getEquipment() != null && !schema.getEquipment().isEmpty()) {
            if (commandId == null || commandId.isBlank()) {
                commandId = request.getStatus();
            }
            if (commandId == null || commandId.isBlank()) {
                throw new BadRequestException("commandId is required for this PLC schema");
            }
            PlcSchema.Command defined = plcSchemaService.requireCommand(schema, equipment, commandId);
            status = PlcPayloadFields.normalizeStatus(
                    request.getStatus() != null && !request.getStatus().isBlank()
                            ? request.getStatus()
                            : commandId);
            if (defined.getPayload() != null && defined.getPayload().containsKey("status")
                    && defined.getPayload().get("status") != null) {
                status = PlcPayloadFields.normalizeStatus(String.valueOf(defined.getPayload().get("status")));
            }
        } else {
            status = PlcPayloadFields.normalizeStatus(request.getStatus());
        }

        PlcEquipment row = plcEquipmentRepository.findByDeviceIdAndEquipment(device.getId(), equipment)
                .orElseGet(() -> {
                    if (schema == null || plcSchemaService.findEquipment(schema, equipment) == null) {
                        throw new BadRequestException(
                                "Unknown equipment '" + equipment + "'. Configure it in the PLC schema or wait for a report.");
                    }
                    return PlcEquipment.builder()
                            .tenantId(device.getTenantId())
                            .plantId(device.getPlantId())
                            .deviceId(device.getId())
                            .equipment(equipment)
                            .build();
                });

        String messageId = "plc-" + UUID.randomUUID();
        String topic = PlcIngestService.writeTopic(
                mqttBrokerProperties.getPlcWriteTopicTemplate(),
                device.getTenantId(),
                device.getPlantId(),
                device.getDeviceUid());
        String payload = buildPayload(device, equipment, status, messageId, commandId, request.getPayload(), schema, config);
        String excerpt = payload.length() > 512 ? payload.substring(0, 512) : payload;

        PlcCommand command = plcCommandRepository.save(PlcCommand.builder()
                .tenantId(device.getTenantId())
                .plantId(device.getPlantId())
                .deviceId(device.getId())
                .equipment(equipment)
                .requestedStatus(status)
                .commandState(PlcCommandState.SUBMITTED)
                .messageId(messageId)
                .writeTopic(topic)
                .payloadExcerpt(excerpt)
                .requestedBy(principal.getId())
                .build());

        row.setPendingStatus(status);
        row.setPendingCommandId(command.getId());
        row.setPendingSince(LocalDateTime.now());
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
                    publish.published(), publish.error(), config == null ? null : config.getVersion());
        } catch (Exception ignored) {
            // Diagnostic log must not fail the command.
        }

        return PlcCommandResponse.builder()
                .commandId(command.getId())
                .equipmentId(row.getId())
                .plantId(device.getPlantId())
                .deviceId(device.getId())
                .deviceUid(device.getDeviceUid())
                .equipment(equipment)
                .requestedStatus(status)
                .reportedStatus(row.getReportedStatus())
                .commandState(command.getCommandState())
                .messageId(messageId)
                .writeTopic(topic)
                .published(publish.published())
                .publishError(command.getPublishError())
                .createdAt(command.getCreatedAt())
                .build();
    }

    private String buildPayload(Device device, String equipment, String status, String messageId,
                                String commandId, java.util.Map<String, Object> extra, PlcSchema schema,
                                DevicePayloadConfig config) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("schemaVersion", config == null ? "1.0" : String.valueOf(config.getVersion()));
        root.put("deviceId", device.getDeviceUid());
        root.put("plantId", device.getPlantId());
        if (device.getTenantId() != null) {
            root.put("tenantId", device.getTenantId().toString());
        }
        root.put("messageId", messageId);
        root.put("timestamp", DateTimeFormatter.ISO_INSTANT.format(java.time.Instant.now().atOffset(ZoneOffset.UTC)));
        root.put("equipment", equipment);
        root.put("status", status);
        if (commandId != null && !commandId.isBlank()) {
            root.put("commandId", commandId);
        }
        if (schema != null) {
            PlcSchema.Command defined = plcSchemaService.findEquipment(schema, equipment) == null
                    ? null
                    : plcSchemaService.findEquipment(schema, equipment).getCommands().stream()
                    .filter(c -> commandId != null && commandId.equalsIgnoreCase(c.getId()))
                    .findFirst()
                    .orElse(null);
            if (defined != null && defined.getPayload() != null) {
                defined.getPayload().forEach((key, value) -> root.set(key, objectMapper.valueToTree(value)));
            }
        }
        if (extra != null) {
            extra.forEach((key, value) -> root.set(key, objectMapper.valueToTree(value)));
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
        DevicePayloadConfig config = device == null ? null
                : payloadConfigRepository.findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(device.getId()).orElse(null);
        PlcSchema schema = config == null ? null : plcSchemaService.parse(config.getSchemaJson());
        PlcSchema.Equipment def = schema == null ? null : plcSchemaService.findEquipment(schema, row.getEquipment());
        java.util.List<java.util.Map<String, Object>> commands = java.util.List.of();
        if (def != null && def.getCommands() != null) {
            commands = def.getCommands().stream().map(cmd -> {
                java.util.Map<String, Object> map = new java.util.LinkedHashMap<>();
                map.put("id", cmd.getId());
                map.put("label", cmd.getLabel() == null ? cmd.getId() : cmd.getLabel());
                map.put("payload", cmd.getPayload());
                return map;
            }).toList();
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
                .parameters(row.getParameters())
                .commands(commands)
                .configVersion(row.getConfigVersion())
                .reportedStatus(row.getReportedStatus())
                .reportedAt(row.getReportedAt())
                .pendingStatus(row.getPendingStatus())
                .pendingCommandId(row.getPendingCommandId())
                .pendingSince(row.getPendingSince())
                .lastCommandError(row.getLastCommandError())
                .lastTopic(row.getLastTopic())
                .plcEnabled(plant != null && plant.isPlcEnabled())
                .updatedAt(row.getUpdatedAt())
                .build();
    }

    private void assertSuperAdmin(UserPrincipal principal) {
        if (!plantAccessService.isSuperAdmin(principal)) {
            throw new AccessDeniedException("Only Super Admin can access PLC management");
        }
        plantAccessService.assertPlantAppUser(principal);
    }

    private static String trimError(String error) {
        if (error == null) {
            return null;
        }
        return error.length() > 512 ? error.substring(0, 512) : error;
    }
}
