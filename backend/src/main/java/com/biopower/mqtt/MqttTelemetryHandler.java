// PURPOSE: MQTT ingest/health adapter for SWARM device telemetry.
// Supports legacy and device-centric MQTT architecture.

package com.biopower.mqtt;

import com.biopower.exception.BadRequestException;
import com.biopower.exception.UnauthorizedException;

import com.biopower.model.entity.Device;

import com.biopower.model.enums.IngestTransport;
import com.biopower.model.enums.SensorType;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.DeviceKind;

import com.biopower.repository.DeviceRepository;

import com.biopower.security.DevicePrincipal;

import com.biopower.service.DevicePayloadConfigService;
import com.biopower.service.PlcIngestService;
import com.biopower.service.TelemetryIngestService;

import com.biopower.util.PlcPayloadFields;
import com.biopower.util.DeviceSecretHasher;
import com.biopower.util.DeviceStatuses;

import com.biopower.telemetry.IngestEnvelope;
import com.biopower.telemetry.IngestPoint;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses MQTT payloads into the existing SWARM ingestion pipeline.
 *
 * Supports:
 *
 * 1. Legacy tenant/plant-based MQTT topics.
 * 2. Device-centric MQTT topics.
 * 3. PLC telemetry.
 * 4. Legacy single-point sensor telemetry.
 *
 * Device-centric ownership is resolved by
 * HardwareMqttTelemetryHandler before ingestion.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class MqttTelemetryHandler {

    // ---------------------------------------------------------
    // Legacy MQTT topic patterns
    // ---------------------------------------------------------

    public static final Pattern SWARM_V1_TELEMETRY =
            Pattern.compile(
                    "^swarm/v1/([^/]+)/(\\d+)/([^/]+)/telemetry$"
            );

    public static final Pattern SWARM_V1_PLC =
            Pattern.compile(
                    "^swarm/v1/([^/]+)/(\\d+)/([^/]+)/plc$"
            );

    // ---------------------------------------------------------
    // Device-centric MQTT topic pattern
    // ---------------------------------------------------------

    public static final Pattern HARDWARE_V1_TOPIC =
            Pattern.compile(
                    "^swarm/v1/devices/([A-Z0-9_-]{1,64})/(telemetry|plc)$"
            );

    // ---------------------------------------------------------
    // Existing dependencies
    // ---------------------------------------------------------

    private final TelemetryIngestService telemetryIngestService;

    private final DeviceRepository deviceRepository;

    private final ObjectMapper objectMapper;

    private final PlcIngestService plcIngestService;

    private final DevicePayloadConfigService
            devicePayloadConfigService;

    @Value("${mqtt.trust-broker-acls:true}")
    private boolean trustBrokerAcls;

    // ---------------------------------------------------------
    // Main MQTT message handler
    // ---------------------------------------------------------

    public void handle(
            String topic,
            String payload,
            String mqttUsername,
            String mqttPassword
    ) {

        String excerpt =
                payload != null && payload.length() > 512
                        ? payload.substring(0, 512)
                        : payload;

        try {

            JsonNode root = objectMapper.readTree(payload);

            if (root == null || !root.isObject()) {

                throw new BadRequestException(
                        "MQTT payload must be a JSON object"
                );
            }

            TopicContext topicCtx = parseTopic(topic);

            authenticateMqttDevice(
                    topicCtx,
                    root,
                    mqttUsername,
                    mqttPassword
            );

            assertIdentityAgreement(
                    topicCtx,
                    root
            );

            boolean plcTopic = topic != null
                    && (
                        SWARM_V1_PLC.matcher(topic).matches()
                        || (
                            HARDWARE_V1_TOPIC.matcher(topic).matches()
                            && topic.endsWith("/plc")
                        )
                    );

            boolean hasPlcFields =
                    PlcPayloadFields.present(
                            text(root, "equipment"),
                            text(root, "status")
                    );

            boolean hasPlcArray =
                    root.has("equipment")
                            && (
                                root.get("equipment").isArray()
                                || (
                                    root.get("equipment").isObject()
                                    && !root.get("equipment").has("status")
                                )
                            );

            String plcMessageType = text(root, "messageType");
            boolean hasPlcMessageType = plcMessageType != null
                    && (
                        "DISCOVERY".equalsIgnoreCase(plcMessageType)
                        || "TELEMETRY".equalsIgnoreCase(plcMessageType)
                        || "COMMAND_RESULT".equalsIgnoreCase(plcMessageType)
                        || "COMMAND".equalsIgnoreCase(plcMessageType)
                    );

            boolean hasPlc =
                    hasPlcFields
                            || hasPlcArray
                            || hasPlcMessageType
                            || plcTopic;

            boolean hasReadingsArray =
                    root.has("readings")
                            && root.get("readings").isArray();

            boolean hasReadings =
                    hasReadingsArray
                            && !root.get("readings").isEmpty();

            Device device = authenticatedDevice();

            // PLC ingestion.

            if (hasPlc) {

                try {

                    ingestPlc(
                            topicCtx,
                            root,
                            topic,
                            device
                    );

                    logMqtt(
                            device,
                            topic,
                            root,
                            true,
                            null
                    );

                } catch (RuntimeException ex) {

                    logMqtt(
                            device,
                            topic,
                            root,
                            false,
                            ex.getMessage()
                    );

                    throw ex;
                }
            }

            // Sensor telemetry ingestion (IoT).
            // Exclusive PLC protocol messageTypes never enter the IoT readings pipeline.

            boolean exclusivePlcProtocol = hasPlcMessageType;

            if (hasReadings && !exclusivePlcProtocol) {

                ingestV1(
                        topicCtx,
                        root,
                        excerpt,
                        topic
                );

            } else if (!hasPlc && hasReadingsArray) {

                throw new BadRequestException(
                        "readings array is required"
                );

            } else if (!hasPlc) {

                ingestLegacy(
                        topicCtx,
                        root,
                        excerpt,
                        topic
                );
            }

        } catch (UnauthorizedException | BadRequestException ex) {

            log.warn(
                    "MQTT ingest rejected topic={}: {}",
                    topic,
                    ex.getMessage()
            );

            throw ex;

        } catch (Exception ex) {

            log.warn(
                    "MQTT message processing failed topic={}: {}",
                    topic,
                    ex.getMessage()
            );

            throw new BadRequestException(
                    "Invalid MQTT telemetry payload"
            );

        } finally {

            SecurityContextHolder.clearContext();
        }
    }

    // ---------------------------------------------------------
    // Authenticated ingestion entry point
    // ---------------------------------------------------------

    /**
     * Used by authenticated callers, including the
     * device-centric hardware MQTT routing service.
     */
    public void handleAuthenticated(
            String topic,
            String payload
    ) {

        handle(
                topic,
                payload,
                null,
                null
        );
    }

    // ---------------------------------------------------------
    // MQTT device authentication
    // ---------------------------------------------------------

    private void authenticateMqttDevice(
            TopicContext topicCtx,
            JsonNode root,
            String mqttUsername,
            String mqttPassword
    ) {

        DevicePrincipal existing = null;

        if (SecurityContextHolder.getContext()
                .getAuthentication()
                instanceof DevicePrincipal dp) {

            existing = dp;
        }

        // Device-centric hardware has already been authenticated
        // by HardwareMqttTelemetryHandler.

        if (existing != null) {

            validateTopicMatchesDevice(
                    topicCtx,
                    existing.getPlantId(),
                    existing.getDeviceUid(),
                    existing.getCompanyId()
            );

            return;
        }

        String deviceUid =
                topicCtx != null
                        ? topicCtx.deviceUid()
                        : text(root, "deviceId");

        if (deviceUid == null || deviceUid.isBlank()) {

            deviceUid = text(
                    root,
                    "deviceId"
            );
        }

        if (mqttUsername != null
                && !mqttUsername.isBlank()) {

            deviceUid = mqttUsername.trim();
        }

        if (deviceUid == null || deviceUid.isBlank()) {

            // Preserve existing legacy compatibility.

            if (topicCtx == null
                    && root.has("plantId")
                    && root.has("nodeId")) {

                return;
            }

            throw new UnauthorizedException(
                    "MQTT device identity required"
            );
        }

        Device device =
                deviceRepository
                        .findFirstByDeviceUid(deviceUid)
                        .orElseThrow(
                                () -> new UnauthorizedException(
                                        "Unknown MQTT device"
                                )
                        );

        if (!DeviceStatuses.canPublish(device)) {

            throw new UnauthorizedException(
                    "Device is " + device.getLifecycle()
            );
        }

        if (!DeviceStatuses.credentialsIssued(device)
                && (
                    mqttPassword == null
                    || mqttPassword.isBlank()
                )) {

            throw new UnauthorizedException(
                    "Device is not provisioned"
            );
        }

        if (mqttPassword != null
                && !mqttPassword.isBlank()) {

            if (!DeviceSecretHasher.matches(
                    mqttPassword,
                    device.getSecretHash()
            )) {

                throw new UnauthorizedException(
                        "Invalid MQTT device credentials"
                );
            }

        } else if (!trustBrokerAcls) {

            throw new UnauthorizedException(
                    "MQTT device credentials required"
            );
        }

        validateTopicMatchesDevice(
                topicCtx,
                device.getPlantId(),
                device.getDeviceUid(),
                device.getTenantId()
        );

        SecurityContextHolder.getContext()
                .setAuthentication(

                        new DevicePrincipal(

                                device.getId(),
                                device.getDeviceUid(),
                                device.getPlantId(),
                                device.getTenantId(),
                                device.getChipId(),
                                device.getDeviceKind(),
                                device.isLegacyCompat(),
                                device.getConfigVersion()
                        )
                );
    }

    // ---------------------------------------------------------
    // Topic ownership validation
    // ---------------------------------------------------------

    private void validateTopicMatchesDevice(
            TopicContext topicCtx,
            Long plantId,
            String deviceUid,
            UUID tenantId
    ) {

        if (topicCtx == null) {
            return;
        }

        if (!topicCtx.plantId().equals(plantId)) {

            throw new UnauthorizedException(
                    "MQTT topic plant does not match registered device plant"
            );
        }

        if (!topicCtx.deviceUid()
                .equalsIgnoreCase(deviceUid)) {

            throw new UnauthorizedException(
                    "MQTT topic device does not match authenticated device"
            );
        }

        String topicTenant =
                topicCtx.tenantId();

        if (topicTenant == null
                || topicTenant.isBlank()
                || "_".equals(topicTenant)
                || tenantId == null) {

            return;
        }

        try {

            UUID parsed = UUID.fromString(
                    topicTenant
            );

            if (!tenantId.equals(parsed)) {

                throw new UnauthorizedException(
                        "MQTT topic tenant does not match registered device tenant"
                );
            }

        } catch (IllegalArgumentException notUuid) {

            // Preserve compatibility with legacy numeric
            // tenant identifiers.

            log.debug(
                    "MQTT topic tenant '{}' is not a UUID; registered tenant is {}",
                    topicTenant,
                    tenantId
            );
        }
    }

    // ---------------------------------------------------------
    // Payload identity validation
    // ---------------------------------------------------------

    private void assertIdentityAgreement(
            TopicContext topicCtx,
            JsonNode root
    ) {

        String payloadDeviceId =
                text(root, "deviceId");

        if (payloadDeviceId != null
                && !payloadDeviceId.isBlank()) {

            String trimmed =
                    payloadDeviceId.trim();

            if (topicCtx != null
                    && !topicCtx.deviceUid()
                            .equalsIgnoreCase(trimmed)) {

                throw new UnauthorizedException(
                        "MQTT payload deviceId does not match topic device"
                );
            }

            if (SecurityContextHolder.getContext()
                    .getAuthentication()
                    instanceof DevicePrincipal principal

                    && !principal.getDeviceUid()
                            .equalsIgnoreCase(trimmed)) {

                throw new UnauthorizedException(
                        "MQTT payload deviceId does not match authenticated device"
                );
            }
        }

        if (root.has("plantId")
                && !root.get("plantId").isNull()) {

            long payloadPlant =
                    root.get("plantId").asLong();

            if (topicCtx != null
                    && !topicCtx.plantId().equals(payloadPlant)) {

                throw new UnauthorizedException(
                        "MQTT payload plantId does not match topic plant"
                );
            }

            if (SecurityContextHolder.getContext()
                    .getAuthentication()
                    instanceof DevicePrincipal principal

                    && !java.util.Objects.equals(
                            principal.getPlantId(),
                            payloadPlant
                    )) {

                throw new UnauthorizedException(
                        "MQTT payload plantId does not match authenticated device plant"
                );
            }
        }
    }

    // ---------------------------------------------------------
    // SWARM V1 sensor telemetry
    // ---------------------------------------------------------

    private void ingestV1(
            TopicContext topicCtx,
            JsonNode root,
            String excerpt,
            String topic
    ) {

        JsonNode readingsNode =
                root.get("readings");

        if (readingsNode == null
                || !readingsNode.isArray()
                || readingsNode.isEmpty()) {

            throw new BadRequestException(
                    "readings array is required"
            );
        }

        List<IngestPoint> points =
                new ArrayList<>();

        for (JsonNode reading : readingsNode) {

            if (!reading.has("value")
                    || reading.get("value").isNull()) {

                throw new BadRequestException(
                        "Each reading requires a numeric value"
                );
            }

            if (!reading.has("channelId")
                    && !reading.has("nodeId")
                    && !reading.has("sensorType")) {

                throw new BadRequestException(
                        "Each reading needs channelId or nodeId"
                );
            }

            points.add(

                    IngestPoint.builder()

                            .channelId(
                                    reading.has("channelId")
                                            ? reading.get("channelId").asText()
                                            : null
                            )

                            .nodeId(
                                    reading.has("nodeId")
                                            && !reading.get("nodeId").isNull()

                                            ? reading.get("nodeId").asLong()

                                            : null
                            )

                            .sensorType(
                                    parseSensorType(reading)
                            )

                            .unit(
                                    text(reading, "unit")
                            )

                            .name(
                                    firstText(
                                            reading,
                                            "name",
                                            "instrumentTag",
                                            "tag"
                                    )
                            )

                            .value(
                                    reading.get("value").asDouble()
                            )

                            .build()
            );
        }

        Long plantId =
                registeredPlantId();

        if (plantId == null) {

            plantId = topicCtx != null

                    ? topicCtx.plantId()

                    : (
                        root.has("plantId")
                                ? root.get("plantId").asLong()
                                : null
                    );
        }

        String deviceUid =
                topicCtx != null

                        ? topicCtx.deviceUid()

                        : text(root, "deviceId");

        IngestEnvelope envelope =
                IngestEnvelope.builder()

                        .transport(
                                IngestTransport.MQTT
                        )

                        .schemaVersion(
                                text(root, "schemaVersion") != null

                                        ? text(root, "schemaVersion")

                                        : "1.0"
                        )

                        .messageId(
                                text(root, "messageId")
                        )

                        .plantId(plantId)

                        .deviceUid(deviceUid)

                        .chipId(
                                text(root, "chipId")
                        )

                        .firmwareVersion(
                                text(root, "firmwareVersion")
                        )

                        .rssi(
                                root.has("rssi")
                                        && !root.get("rssi").isNull()

                                        ? root.get("rssi").asInt()

                                        : null
                        )

                        .ip(
                                text(root, "ip")
                        )

                        .sourceTimestamp(
                                parseTimestamp(
                                        root.get("timestamp")
                                )
                        )

                        .readings(points)

                        .topic(topic)

                        .payloadExcerpt(excerpt)

                        .build();

        telemetryIngestService.ingest(envelope);
    }

    // ---------------------------------------------------------
    // Legacy single-point telemetry
    // ---------------------------------------------------------

    private void ingestLegacy(
            TopicContext topicCtx,
            JsonNode root,
            String excerpt,
            String topic
    ) {

        IngestPoint point =
                IngestPoint.builder()

                        .nodeId(
                                root.has("nodeId")

                                        ? root.get("nodeId").asLong()

                                        : null
                        )

                        .sensorType(
                                SensorType.valueOf(
                                        root.get("sensorType")
                                                .asText()
                                                .toUpperCase()
                                )
                        )

                        .value(
                                root.get("value").asDouble()
                        )

                        .build();

        Long plantId =
                registeredPlantId();

        if (plantId == null) {

            plantId = topicCtx != null

                    ? topicCtx.plantId()

                    : root.get("plantId").asLong();
        }

        IngestEnvelope envelope =
                IngestEnvelope.builder()

                        .transport(
                                IngestTransport.MQTT
                        )

                        .schemaVersion(
                                "legacy-mqtt"
                        )

                        .plantId(plantId)

                        .deviceUid(
                                topicCtx != null

                                        ? topicCtx.deviceUid()

                                        : text(root, "deviceId")
                        )

                        .sourceTimestamp(
                                root.has("timestamp")

                                        ? parseTimestamp(
                                                root.get("timestamp")
                                        )

                                        : null
                        )

                        .readings(
                                List.of(point)
                        )

                        .topic(topic)

                        .payloadExcerpt(excerpt)

                        .build();

        telemetryIngestService.ingest(envelope);
    }

    // ---------------------------------------------------------
    // PLC telemetry ingestion
    // ---------------------------------------------------------

    private void ingestPlc(
            TopicContext topicCtx,
            JsonNode root,
            String topic,
            Device device
    ) {

        if (device != null) {

            DeviceKind kind =
                    device.getDeviceKind();

            if (kind == DeviceKind.IOT
                    || kind == DeviceKind.MQTT_GATEWAY
                    || kind == DeviceKind.REST_GATEWAY) {

                throw new BadRequestException(
                        "IoT devices do not accept PLC telemetry"
                );
            }

            if (DeviceCapability.of(kind)
                    != DeviceCapability.PLC

                    && kind != DeviceKind.ESP_HUB) {

                throw new BadRequestException(
                        "Device is not registered for PLC telemetry"
                );
            }

            plcIngestService.ingestPayload(
                    device,
                    root,
                    topic
            );

            return;
        }

        Long plantId =
                registeredPlantId();

        if (plantId == null) {

            plantId = topicCtx != null

                    ? topicCtx.plantId()

                    : (
                        root.has("plantId")

                                ? root.get("plantId").asLong()

                                : null
                    );
        }

        String deviceUid =
                topicCtx != null

                        ? topicCtx.deviceUid()

                        : text(root, "deviceId");

        plcIngestService.ingest(

                PlcIngestService.Report.builder()

                        .transport(
                                IngestTransport.MQTT
                        )

                        .plantId(plantId)

                        .deviceUid(deviceUid)

                        .equipment(
                                text(root, "equipment")
                        )

                        .status(
                                text(root, "status")
                        )

                        .messageId(
                                text(root, "messageId")
                        )

                        .topic(topic)

                        .schemaVersion(
                                text(root, "schemaVersion")
                        )

                        .build()
        );
    }

    // ---------------------------------------------------------
    // Authenticated device lookup
    // ---------------------------------------------------------

    private Device authenticatedDevice() {

        if (SecurityContextHolder.getContext()
                .getAuthentication()
                instanceof DevicePrincipal principal) {

            return deviceRepository
                    .findById(
                            principal.getDeviceId()
                    )
                    .orElse(null);
        }

        return null;
    }

    // ---------------------------------------------------------
    // MQTT payload diagnostic logging
    // ---------------------------------------------------------

    private void logMqtt(
            Device device,
            String topic,
            JsonNode payload,
            boolean valid,
            String error
    ) {

        if (devicePayloadConfigService == null) {

            return;
        }

        try {

            devicePayloadConfigService.log(

                    device,

                    "IN",

                    topic,

                    payload,

                    valid,

                    error,

                    device == null

                            ? null

                            : device.getConfigVersion()
            );

        } catch (Exception ignored) {

            // Diagnostic logging must not fail ingestion.
        }
    }

    // ---------------------------------------------------------
    // MQTT topic parser
    // ---------------------------------------------------------

    private TopicContext parseTopic(String topic) {

        if (topic == null || topic.isBlank()) {

            return null;
        }

        // =====================================================
        // NEW: Device-centric architecture
        // =====================================================

        if (HardwareMqttTelemetryHandler
                .isHardwareTopic(topic)) {

            Matcher hardware =
                    HARDWARE_V1_TOPIC.matcher(topic);

            if (!hardware.matches()) {

                throw new BadRequestException(
                        "Invalid hardware telemetry topic"
                );
            }

            if (!(SecurityContextHolder.getContext()
                    .getAuthentication()
                    instanceof DevicePrincipal principal)) {

                throw new UnauthorizedException(
                        "Hardware authentication required"
                );
            }

            String deviceUid =
                    hardware.group(1);

            if (!deviceUid.equals(
                        principal.getDeviceUid()
                    )

                    || principal.getCompanyId() == null

                    || principal.getPlantId() == null) {

                throw new UnauthorizedException(
                        "Invalid hardware device assignment"
                );
            }

            // Tenant and plant originate from the
            // authenticated database mapping.

            return new TopicContext(

                    principal.getCompanyId().toString(),

                    principal.getPlantId(),

                    deviceUid
            );
        }

        // =====================================================
        // EXISTING: Tenant-based telemetry
        // =====================================================

        Matcher telemetry =
                SWARM_V1_TELEMETRY.matcher(topic);

        if (telemetry.matches()) {

            return new TopicContext(

                    telemetry.group(1),

                    Long.parseLong(
                            telemetry.group(2)
                    ),

                    telemetry.group(3)
            );
        }

        // =====================================================
        // EXISTING: Tenant-based PLC telemetry
        // =====================================================

        Matcher plc =
                SWARM_V1_PLC.matcher(topic);

        if (plc.matches()) {

            return new TopicContext(

                    plc.group(1),

                    Long.parseLong(
                            plc.group(2)
                    ),

                    plc.group(3)
            );
        }

        return null;
    }

    // ---------------------------------------------------------
    // Registered plant lookup
    // ---------------------------------------------------------

    private Long registeredPlantId() {

        if (SecurityContextHolder.getContext()
                .getAuthentication()
                instanceof DevicePrincipal principal) {

            return principal.getPlantId();
        }

        return null;
    }

    // ---------------------------------------------------------
    // Timestamp parser
    // ---------------------------------------------------------

    private LocalDateTime parseTimestamp(
            JsonNode node
    ) {

        if (node == null || node.isNull()) {

            return null;
        }

        String text = node.asText();

        try {

            if (text.endsWith("Z")
                    || text.contains("+")) {

                return LocalDateTime.ofInstant(

                        Instant.parse(text),

                        ZoneOffset.UTC
                );
            }

            return LocalDateTime.parse(text);

        } catch (DateTimeParseException ex) {

            throw new BadRequestException(
                    "Invalid timestamp"
            );
        }
    }

    // ---------------------------------------------------------
    // JSON field helpers
    // ---------------------------------------------------------

    private String text(
            JsonNode root,
            String field
    ) {

        return root.has(field)
                && !root.get(field).isNull()

                ? root.get(field).asText()

                : null;
    }

    private String firstText(
            JsonNode root,
            String... fields
    ) {

        for (String field : fields) {

            String value =
                    text(root, field);

            if (value != null
                    && !value.isBlank()) {

                return value;
            }
        }

        return null;
    }

    // ---------------------------------------------------------
    // Sensor type parser
    // ---------------------------------------------------------

    private SensorType parseSensorType(
            JsonNode reading
    ) {

        String raw =
                text(reading, "sensorType");

        if (raw == null || raw.isBlank()) {

            return null;
        }

        try {

            return SensorType.valueOf(
                    raw.trim().toUpperCase()
            );

        } catch (IllegalArgumentException unknown) {

            return SensorType.GENERIC;
        }
    }

    // ---------------------------------------------------------
    // MQTT topic context
    // ---------------------------------------------------------

    public record TopicContext(

            String tenantId,

            Long plantId,

            String deviceUid

    ) {
    }
}
