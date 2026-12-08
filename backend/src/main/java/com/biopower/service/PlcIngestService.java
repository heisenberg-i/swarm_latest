// PURPOSE: Persist PLC discovery, telemetry, and command results; PLC remains source of truth.
package com.biopower.service;

import com.biopower.exception.BadRequestException;
import com.biopower.exception.UnauthorizedException;
import com.biopower.model.entity.Device;
import com.biopower.model.entity.PlcCommand;
import com.biopower.model.entity.PlcEquipment;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.DeviceKind;
import com.biopower.model.enums.DeviceLifecycle;
import com.biopower.model.enums.IngestTransport;
import com.biopower.model.enums.PlcCommandState;
import com.biopower.plc.PlcProtocolService;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlcIngestService {

    private final DeviceRepository deviceRepository;
    private final PlcEquipmentRepository plcEquipmentRepository;
    private final PlcCommandRepository plcCommandRepository;
    private final PlcProtocolService plcProtocolService;
    private final ObjectMapper objectMapper;

    @Transactional
    public PlcEquipment ingest(Report report) {
        Device device = resolveDevice(report);
        assertPlcCapable(device);
        String equipment = PlcPayloadFields.normalizeEquipment(report.getEquipment());
        String status = report.getStatus() == null || report.getStatus().isBlank()
                ? "UNKNOWN"
                : PlcPayloadFields.normalizeStatus(report.getStatus());
        return persistTelemetry(device, report, equipment, status, report.getControlMode(), report.getParameters());
    }

    @Transactional
    public void ingestPayload(Device device, JsonNode root, String topic) {
        assertPlcCapable(device);
        String messageType = plcProtocolService.messageType(root);
        if ("DISCOVERY".equals(messageType)) {
            ingestDiscovery(device, root, topic);
            return;
        }
        if ("COMMAND_RESULT".equals(messageType)) {
            ingestCommandResult(device, root, topic);
            return;
        }
        if ("TELEMETRY".equals(messageType) || plcProtocolService.isV2(root)) {
            ingestTelemetryMessage(device, root, topic);
            return;
        }
        // Legacy v1 / schema-array without messageType
        ingestTelemetryMessage(device, root, topic);
    }

    private void ingestDiscovery(Device device, JsonNode root, String topic) {
        List<String> errors = plcProtocolService.validateDiscovery(root);
        if (!errors.isEmpty()) {
            throw new BadRequestException(String.join("; ", errors));
        }
        String inventoryMode = text(root, "inventoryMode");
        boolean full = inventoryMode == null || "FULL".equalsIgnoreCase(inventoryMode);
        Integer inventoryVersion = root.has("inventoryVersion") && root.get("inventoryVersion").isNumber()
                ? root.get("inventoryVersion").asInt()
                : null;
        String messageId = text(root, "messageId");
        LocalDateTime now = LocalDateTime.now();
        Set<String> seen = new HashSet<>();

        for (JsonNode item : root.get("equipment")) {
            String equipmentId = plcProtocolService.equipmentId(item);
            if (equipmentId == null) {
                continue;
            }
            PlcPayloadFields.normalizeEquipment(equipmentId);
            seen.add(equipmentId);
            PlcEquipment row = plcEquipmentRepository.findByDeviceIdAndEquipment(device.getId(), equipmentId)
                    .orElseGet(() -> PlcEquipment.builder()
                            .tenantId(device.getTenantId())
                            .plantId(device.getPlantId())
                            .deviceId(device.getId())
                            .equipment(equipmentId)
                            .present(true)
                            .build());
            if (inventoryVersion != null && row.getInventoryVersion() != null
                    && inventoryVersion < row.getInventoryVersion()) {
                log.info("Ignoring stale discovery device={} inventoryVersion={}",
                        device.getDeviceUid(), inventoryVersion);
                touchDevice(device);
                return;
            }
            row.setTenantId(device.getTenantId());
            row.setPlantId(device.getPlantId());
            row.setName(text(item, "name"));
            row.setEquipmentType(text(item, "type"));
            row.setCapabilities(plcProtocolService.capabilitiesFromDiscoveryItem(item));
            if (item.has("capabilityVersion") && item.get("capabilityVersion").isNumber()) {
                row.setCapabilityVersion(item.get("capabilityVersion").asInt());
            }
            row.setInventoryVersion(inventoryVersion);
            row.setPresent(true);
            row.setRetiredAt(null);
            row.setLastDiscoveryAt(now);
            row.setDiscoveryMessageId(messageId);
            row.setLastTopic(topic);
            if (row.getReportedStatus() == null) {
                row.setReportedStatus("UNKNOWN");
            }
            if (row.getControlMode() == null) {
                row.setControlMode("UNKNOWN");
            }
            plcEquipmentRepository.save(row);
        }

        if (full && inventoryVersion != null) {
            for (PlcEquipment existing : plcEquipmentRepository.findByPlantIdOrderByEquipmentAsc(device.getPlantId())) {
                if (!existing.getDeviceId().equals(device.getId()) || !existing.isPresent()) {
                    continue;
                }
                if (!seen.contains(existing.getEquipment())) {
                    existing.setPresent(false);
                    existing.setRetiredAt(now);
                    plcEquipmentRepository.save(existing);
                }
            }
        }
        touchDevice(device);
        log.info("PLC discovery stored device={} count={} full={} inventoryVersion={}",
                device.getDeviceUid(), seen.size(), full, inventoryVersion);
    }

    private void ingestTelemetryMessage(Device device, JsonNode root, String topic) {
        if ("TELEMETRY".equals(plcProtocolService.messageType(root))) {
            List<String> errors = plcProtocolService.validateTelemetry(root);
            if (!errors.isEmpty()) {
                throw new BadRequestException(String.join("; ", errors));
            }
        }
        List<JsonNode> items = plcProtocolService.extractEquipmentNodes(root);
        if (items.isEmpty()) {
            String equipment = text(root, "equipment");
            String status = text(root, "status");
            if (equipment == null || status == null) {
                throw new BadRequestException("PLC telemetry requires equipment and status");
            }
            ingest(Report.builder()
                    .transport(IngestTransport.MQTT)
                    .plantId(device.getPlantId())
                    .deviceUid(device.getDeviceUid())
                    .equipment(equipment)
                    .status(status)
                    .controlMode(text(root, "controlMode"))
                    .messageId(text(root, "messageId"))
                    .topic(topic)
                    .schemaVersion(text(root, "schemaVersion"))
                    .parameters(parametersFromLegacy(root))
                    .build());
            return;
        }
        for (JsonNode item : items) {
            String equipmentId = plcProtocolService.equipmentId(item);
            String status = text(item, "status") != null ? text(item, "status") : text(root, "status");
            if (status == null || status.isBlank()) {
                status = "UNKNOWN";
            }
            ingest(Report.builder()
                    .transport(IngestTransport.MQTT)
                    .plantId(device.getPlantId())
                    .deviceUid(device.getDeviceUid())
                    .equipment(equipmentId)
                    .status(status)
                    .controlMode(text(item, "controlMode"))
                    .messageId(text(root, "messageId"))
                    .topic(topic)
                    .schemaVersion(text(root, "schemaVersion"))
                    .parameters(plcProtocolService.normalizeParameters(item))
                    .acceptedParameters(item.get("acceptedParameters"))
                    .build());
        }
    }

    private void ingestCommandResult(Device device, JsonNode root, String topic) {
        List<String> errors = plcProtocolService.validateCommandResult(root);
        if (!errors.isEmpty()) {
            throw new BadRequestException(String.join("; ", errors));
        }
        String inReplyTo = text(root, "inReplyTo").trim();
        PlcCommand command = plcCommandRepository.findByMessageId(inReplyTo)
                .orElseThrow(() -> new BadRequestException("Unknown inReplyTo command: " + inReplyTo));
        if (!command.getDeviceId().equals(device.getId())) {
            throw new UnauthorizedException("COMMAND_RESULT device mismatch");
        }
        String result = text(root, "result").trim().toUpperCase(Locale.ROOT);
        LocalDateTime now = LocalDateTime.now();
        command.setResultPayload(root);
        command.setInReplyTo(inReplyTo);
        JsonNode error = root.get("error");
        if (error != null && error.isObject()) {
            if (error.hasNonNull("code")) {
                command.setErrorCode(error.get("code").asText());
            }
            if (error.hasNonNull("message")) {
                command.setErrorMessage(trim(error.get("message").asText(), 512));
            }
        }
        switch (result) {
            case "ACCEPTED" -> {
                command.setCommandState(PlcCommandState.ACCEPTED);
                command.setAcceptedAt(now);
            }
            case "EXECUTED" -> {
                command.setCommandState(PlcCommandState.EXECUTED);
                command.setExecutedAt(now);
                command.setAcknowledgedAt(now);
            }
            case "REJECTED" -> command.setCommandState(PlcCommandState.REJECTED);
            case "FAILED" -> command.setCommandState(PlcCommandState.FAILED);
            default -> throw new BadRequestException("Unsupported result: " + result);
        }
        plcCommandRepository.save(command);

        String equipmentId = text(root, "equipmentId");
        if (equipmentId == null) {
            equipmentId = command.getEquipment();
        } else {
            equipmentId = PlcPayloadFields.normalizeEquipment(equipmentId);
        }
        PlcEquipment row = plcEquipmentRepository.findByDeviceIdAndEquipment(device.getId(), equipmentId)
                .orElse(null);
        if (row != null) {
            row.setLastTopic(topic);
            if (command.getId().equals(row.getPendingCommandId())
                    || result.equals("EXECUTED") || result.equals("REJECTED") || result.equals("FAILED")) {
                if (result.equals("EXECUTED") || result.equals("REJECTED") || result.equals("FAILED")) {
                    row.setPendingStatus(null);
                    row.setPendingCommandId(null);
                    row.setPendingSince(null);
                }
            }
            if (result.equals("REJECTED") || result.equals("FAILED")) {
                row.setLastCommandError(command.getErrorMessage() != null
                        ? command.getErrorMessage()
                        : result);
            } else {
                row.setLastCommandError(null);
            }
            JsonNode actual = root.get("actualState");
            if (actual != null && actual.isObject()) {
                if (actual.hasNonNull("controlMode")) {
                    row.setControlMode(actual.get("controlMode").asText().trim().toUpperCase(Locale.ROOT));
                }
                if (actual.hasNonNull("status")) {
                    row.setReportedStatus(PlcPayloadFields.normalizeStatus(actual.get("status").asText()));
                    row.setReportedAt(now);
                    row.setLastTelemetryAt(now);
                }
            }
            plcEquipmentRepository.save(row);
        }
        touchDevice(device);
        log.info("PLC command result device={} inReplyTo={} result={}",
                device.getDeviceUid(), inReplyTo, result);
    }

    private PlcEquipment persistTelemetry(Device device, Report report, String equipment, String status,
                                          String controlMode, JsonNode parameters) {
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

        LocalDateTime now = LocalDateTime.now();
        PlcEquipment row = plcEquipmentRepository.findByDeviceIdAndEquipment(device.getId(), equipment)
                .orElseGet(() -> PlcEquipment.builder()
                        .tenantId(device.getTenantId())
                        .plantId(device.getPlantId())
                        .deviceId(device.getId())
                        .equipment(equipment)
                        .present(true)
                        .controlMode("UNKNOWN")
                        .build());
        row.setTenantId(device.getTenantId());
        row.setPlantId(device.getPlantId());
        row.setPresent(true);
        row.setRetiredAt(null);
        row.setReportedStatus(status);
        row.setReportedAt(now);
        row.setLastTelemetryAt(now);
        row.setLastTopic(report.getTopic());
        if (controlMode != null && !controlMode.isBlank()) {
            row.setControlMode(controlMode.trim().toUpperCase(Locale.ROOT));
        } else if (row.getControlMode() == null) {
            row.setControlMode("UNKNOWN");
        }
        if (parameters != null && !parameters.isNull()) {
            row.setParameters(parameters);
        }
        if (report.getAcceptedParameters() != null && !report.getAcceptedParameters().isNull()) {
            row.setAcceptedParameters(report.getAcceptedParameters());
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
                    cmd.setCommandState(PlcCommandState.EXECUTED);
                    cmd.setExecutedAt(now);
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
                    cmd.setCommandState(PlcCommandState.EXECUTED);
                    cmd.setExecutedAt(now);
                    cmd.setAcknowledgedAt(now);
                    plcCommandRepository.save(cmd);
                }
            });
        }
        PlcEquipment saved = plcEquipmentRepository.save(row);
        touchDevice(device);
        log.info("PLC telemetry stored device={} equipment={} status={} mode={}",
                device.getDeviceUid(), equipment, status, row.getControlMode());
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

    private void touchDevice(Device device) {
        device.setLastSeenAt(Instant.now());
        if (device.getLifecycle() == DeviceLifecycle.COMMISSIONING) {
            device.setLifecycle(DeviceLifecycle.ACTIVE);
        }
        deviceRepository.save(device);
    }

    private JsonNode parametersFromLegacy(JsonNode root) {
        if (root == null || !root.isObject()) {
            return null;
        }
        ObjectNode copy = objectMapper.createObjectNode();
        root.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            if (!List.of("schemaVersion", "deviceId", "plantId", "tenantId", "messageId", "timestamp",
                    "readings", "commandId", "messageType", "equipment", "status", "controlMode").contains(key)) {
                copy.set(key, entry.getValue());
            }
        });
        return copy.size() == 0 ? null : copy;
    }

    private String text(JsonNode root, String field) {
        return root != null && root.has(field) && !root.get(field).isNull() ? root.get(field).asText() : null;
    }

    private static String trim(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() > max ? value.substring(0, max) : value;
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
        private String controlMode;
        private String messageId;
        private String topic;
        private String schemaVersion;
        private JsonNode parameters;
        private JsonNode acceptedParameters;
        private Integer configVersion;
    }
}
