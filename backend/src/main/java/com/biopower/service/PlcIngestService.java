// PURPOSE: Persist ESP32-reported PLC equipment/status without treating a command click as truth.
package com.biopower.service;

import com.biopower.exception.BadRequestException;
import com.biopower.exception.UnauthorizedException;
import com.biopower.model.entity.Device;
import com.biopower.model.entity.DevicePayloadConfig;
import com.biopower.model.entity.PlcCommand;
import com.biopower.model.entity.PlcEquipment;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.DeviceKind;
import com.biopower.model.enums.DeviceLifecycle;
import com.biopower.model.enums.IngestTransport;
import com.biopower.model.enums.PlcCommandState;
import com.biopower.plc.PlcSchema;
import com.biopower.plc.PlcSchemaService;
import com.biopower.repository.DevicePayloadConfigRepository;
import com.biopower.repository.DeviceRepository;
import com.biopower.repository.PlcCommandRepository;
import com.biopower.repository.PlcEquipmentRepository;
import com.biopower.security.DevicePrincipal;
import com.biopower.util.DeviceStatuses;
import com.biopower.util.PlcPayloadFields;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.Builder;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlcIngestService {

    private final DeviceRepository deviceRepository;
    private final PlcEquipmentRepository plcEquipmentRepository;
    private final PlcCommandRepository plcCommandRepository;
    private final DevicePayloadConfigRepository payloadConfigRepository;
    private final PlcSchemaService plcSchemaService;
    private final ObjectMapper objectMapper;

    @Transactional
    public PlcEquipment ingest(Report report) {
        Device device = resolveDevice(report);
        assertPlcCapable(device);
        String equipment = PlcPayloadFields.normalizeEquipment(report.getEquipment());
        String status = report.getStatus() == null || report.getStatus().isBlank()
                ? null
                : PlcPayloadFields.normalizeStatus(report.getStatus());
        return persist(device, report, equipment, status, report.getParameters());
    }

    @Transactional
    public void ingestPayload(Device device, JsonNode root, String topic) {
        assertPlcCapable(device);
        DevicePayloadConfig config = payloadConfigRepository
                .findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(device.getId())
                .orElse(null);
        PlcSchema schema = config == null ? null : plcSchemaService.parse(config.getSchemaJson());
        if (schema != null && schema.getEquipment() != null && !schema.getEquipment().isEmpty()) {
            List<String> errors = plcSchemaService.validateTelemetry(schema, root);
            if (!errors.isEmpty()) {
                throw new BadRequestException(String.join("; ", errors));
            }
        }
        List<JsonNode> items = schema == null
                ? List.of()
                : plcSchemaService.extractEquipmentNodes(root);
        if (items.isEmpty()) {
            ingest(Report.builder()
                    .transport(IngestTransport.MQTT)
                    .plantId(device.getPlantId())
                    .deviceUid(device.getDeviceUid())
                    .equipment(text(root, "equipment"))
                    .status(text(root, "status"))
                    .messageId(text(root, "messageId"))
                    .topic(topic)
                    .schemaVersion(text(root, "schemaVersion"))
                    .parameters(parametersFrom(root))
                    .configVersion(config == null ? null : config.getVersion())
                    .build());
            return;
        }
        for (JsonNode item : items) {
            String equipmentId = item.hasNonNull("id")
                    ? item.get("id").asText()
                    : text(item, "equipment");
            ingest(Report.builder()
                    .transport(IngestTransport.MQTT)
                    .plantId(device.getPlantId())
                    .deviceUid(device.getDeviceUid())
                    .equipment(equipmentId)
                    .status(text(item, "status") != null ? text(item, "status") : text(root, "status"))
                    .messageId(text(root, "messageId"))
                    .topic(topic)
                    .schemaVersion(text(root, "schemaVersion"))
                    .parameters(item)
                    .configVersion(config == null ? null : config.getVersion())
                    .build());
        }
    }

    private PlcEquipment persist(Device device, Report report, String equipment, String status, JsonNode parameters) {
        if (!DeviceStatuses.canPublish(device)) {
            throw new UnauthorizedException("Device is " + device.getLifecycle());
        }
        if (device.getTenantId() == null) {
            throw new BadRequestException("Device is not assigned to a tenant");
        }
        if (report.getPlantId() != null && !report.getPlantId().equals(device.getPlantId())) {
            throw new UnauthorizedException("Plant does not match authenticated device");
        }
        if (report.getDeviceUid() != null && !report.getDeviceUid().isBlank()
                && !report.getDeviceUid().equalsIgnoreCase(device.getDeviceUid())) {
            throw new UnauthorizedException("deviceId does not match authenticated device");
        }
        if (status == null) {
            throw new BadRequestException("status is required");
        }

        LocalDateTime now = LocalDateTime.now();
        PlcEquipment row = plcEquipmentRepository.findByDeviceIdAndEquipment(device.getId(), equipment)
                .orElseGet(() -> PlcEquipment.builder()
                        .tenantId(device.getTenantId())
                        .plantId(device.getPlantId())
                        .deviceId(device.getId())
                        .equipment(equipment)
                        .build());
        row.setTenantId(device.getTenantId());
        row.setPlantId(device.getPlantId());
        row.setReportedStatus(status);
        row.setReportedAt(now);
        row.setLastTopic(report.getTopic());
        if (parameters != null && !parameters.isNull()) {
            row.setParameters(parameters);
        }
        if (report.getConfigVersion() != null) {
            row.setConfigVersion(report.getConfigVersion());
        }
        if (row.getPendingStatus() != null && row.getPendingStatus().equals(status)) {
            row.setPendingStatus(null);
            row.setPendingSince(null);
            Long pendingId = row.getPendingCommandId();
            row.setPendingCommandId(null);
            row.setLastCommandError(null);
            if (pendingId != null) {
                plcCommandRepository.findById(pendingId).ifPresent(cmd -> {
                    cmd.setCommandState(PlcCommandState.ACKNOWLEDGED);
                    cmd.setAcknowledgedAt(now);
                    plcCommandRepository.save(cmd);
                });
            }
        }
        if (report.getMessageId() != null && !report.getMessageId().isBlank()) {
            plcCommandRepository.findByMessageId(report.getMessageId().trim()).ifPresent(cmd -> {
                if (cmd.getDeviceId().equals(device.getId())
                        && cmd.getEquipment().equals(equipment)
                        && cmd.getRequestedStatus().equals(status)) {
                    cmd.setCommandState(PlcCommandState.ACKNOWLEDGED);
                    cmd.setAcknowledgedAt(now);
                    plcCommandRepository.save(cmd);
                }
            });
        }
        PlcEquipment saved = plcEquipmentRepository.save(row);

        device.setLastSeenAt(Instant.now());
        if (device.getLifecycle() == DeviceLifecycle.COMMISSIONING) {
            device.setLifecycle(DeviceLifecycle.ACTIVE);
        }
        deviceRepository.save(device);
        log.info("PLC status stored device={} equipment={} status={} transport={}",
                device.getDeviceUid(), equipment, status,
                report.getTransport() == null ? IngestTransport.MQTT : report.getTransport());
        return saved;
    }

    private Device resolveDevice(Report report) {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof DevicePrincipal principal) {
            return deviceRepository.findById(principal.getDeviceId())
                    .orElseThrow(() -> new UnauthorizedException("Authenticated device no longer exists"));
        }
        if (report.getDeviceUid() == null || report.getDeviceUid().isBlank()) {
            throw new UnauthorizedException("deviceId is required for PLC ingest");
        }
        Device device = deviceRepository.findFirstByDeviceUid(report.getDeviceUid().trim())
                .orElseThrow(() -> new UnauthorizedException("Unknown device"));
        if (report.getPlantId() != null && !report.getPlantId().equals(device.getPlantId())) {
            throw new UnauthorizedException("Cross-plant PLC ingest rejected");
        }
        return device;
    }

    private void assertPlcCapable(Device device) {
        DeviceKind kind = device.getDeviceKind();
        if (kind == DeviceKind.IOT || kind == DeviceKind.MQTT_GATEWAY || kind == DeviceKind.REST_GATEWAY
                || kind == DeviceKind.MANUAL) {
            throw new BadRequestException("IoT devices do not accept PLC telemetry");
        }
        if (DeviceCapability.of(kind) != DeviceCapability.PLC && kind != DeviceKind.ESP_HUB) {
            throw new BadRequestException("Device is not registered for PLC telemetry");
        }
    }

    private JsonNode parametersFrom(JsonNode root) {
        if (root == null || !root.isObject()) {
            return null;
        }
        ObjectNode copy = objectMapper.createObjectNode();
        root.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            if (!List.of("schemaVersion", "deviceId", "plantId", "tenantId", "messageId", "timestamp",
                    "readings", "commandId").contains(key)) {
                copy.set(key, entry.getValue());
            }
        });
        return copy;
    }

    private String text(JsonNode root, String field) {
        return root != null && root.has(field) && !root.get(field).isNull() ? root.get(field).asText() : null;
    }

    public static String writeTopic(String template, UUID tenantId, Long plantId, String deviceUid) {
        String resolved = template == null || template.isBlank()
                ? "swarm/v1/{tenantId}/{plantId}/{deviceUid}/plc/command"
                : template;
        String tenant = tenantId == null ? "_" : tenantId.toString();
        return resolved
                .replace("{tenantId}", tenant)
                .replace("{plantId}", String.valueOf(plantId))
                .replace("{deviceUid}", deviceUid == null ? "" : deviceUid);
    }

    @Data
    @Builder
    public static class Report {
        private IngestTransport transport;
        private Long plantId;
        private String deviceUid;
        private String equipment;
        private String status;
        private String messageId;
        private String topic;
        private String schemaVersion;
        private JsonNode parameters;
        private Integer configVersion;
    }
}
