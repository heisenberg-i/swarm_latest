package com.biopower.mqtt;

import com.biopower.exception.BadRequestException;
import com.biopower.exception.UnauthorizedException;

import com.biopower.model.entity.Device;
import com.biopower.model.entity.HardwareInventory;

import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.HardwareStatus;

import com.biopower.repository.HardwareInventoryRepository;

import com.biopower.security.DevicePrincipal;
import com.biopower.util.DeviceStatuses;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class HardwareMqttTelemetryHandler {

    private static final Pattern HARDWARE_TOPIC = Pattern.compile(
            "^swarm/v1/devices/([A-Z0-9_-]{1,64})/(telemetry|status|plc)$"
    );

    private final HardwareInventoryRepository hardwareRepository;

    private final MqttTelemetryHandler mqttTelemetryHandler;

    private final ObjectMapper objectMapper;

    @Value("${mqtt.trust-broker-acls:true}")
    private boolean trustBrokerAcls;

    public static boolean isHardwareTopic(String topic) {

        return topic != null
                && topic.startsWith("swarm/v1/devices/");
    }

    @Transactional
    public void handle(String topic, String payload) {

        if (!trustBrokerAcls) {

            throw new UnauthorizedException(
                    "Broker ACL trust is required for hardware MQTT ingest"
            );
        }

        Matcher matcher = HARDWARE_TOPIC.matcher(topic);

        if (!matcher.matches()) {

            throw new BadRequestException(
                    "Invalid hardware MQTT topic"
            );
        }

        String deviceUid = matcher.group(1);

        String messageType = matcher.group(2);

        JsonNode root = parsePayload(payload);

        validateIdentity(root, deviceUid);

        HardwareInventory hardware =
                hardwareRepository
                        .findByDeviceUidForUpdate(deviceUid)
                        .orElseThrow(
                                () -> new UnauthorizedException(
                                        "Unknown hardware device"
                                )
                        );

        if (hardware.getStatus() == HardwareStatus.SUSPENDED
                || hardware.getStatus() == HardwareStatus.RETIRED) {

            throw new UnauthorizedException(
                    "Hardware is " + hardware.getStatus()
            );
        }

        if (hardware.getSecretHash() == null
                || hardware.getSecretHash().isBlank()) {

            throw new UnauthorizedException(
                    "Hardware credentials are not provisioned"
            );
        }

        // Data Loggers cannot submit PLC equipment reports.

        if (hardware.getDeviceType() == DeviceCapability.IOT
                && ("plc".equals(messageType)
                    || root.has("equipment"))) {

            throw new UnauthorizedException(
                    "Data Logger cannot publish PLC reports"
            );
        }

        // Device ownership is resolved exclusively from the database.

        if (hardware.getStatus() == HardwareStatus.AVAILABLE) {

            hardware.setLastSeenAt(Instant.now());

            hardwareRepository.save(hardware);

            // Unassigned devices may communicate with the broker,
            // but their customer telemetry is not stored.

            return;
        }

        if (hardware.getStatus() != HardwareStatus.ASSIGNED) {

            throw new UnauthorizedException(
                    "Invalid hardware assignment status"
            );
        }

        Device device = hardware.getDevice();

        if (device == null
                || device.getTenantId() == null
                || device.getPlantId() == null) {

            throw new UnauthorizedException(
                    "Hardware has no valid tenant and plant assignment"
            );
        }

        if (!deviceUid.equals(device.getDeviceUid())) {

            throw new UnauthorizedException(
                    "Hardware and registered device identity mismatch"
            );
        }

        if (DeviceCapability.of(device.getDeviceKind())
                != hardware.getDeviceType()) {

            throw new UnauthorizedException(
                    "Hardware capability mismatch"
            );
        }

        if (!DeviceStatuses.canPublish(device)
                || !DeviceStatuses.credentialsIssued(device)
                || device.getRemovedAt() != null) {

            throw new UnauthorizedException(
                    "Registered device is not permitted to publish"
            );
        }

        hardware.setLastSeenAt(Instant.now());

        hardwareRepository.save(hardware);

        // Status messages update hardware presence only.

        if ("status".equals(messageType)) {
            return;
        }

        if ("telemetry".equals(messageType)) {
            validateReadings(root);
        }

        try {

            SecurityContextHolder.getContext().setAuthentication(
                    new DevicePrincipal(
                            device.getId(),
                            device.getDeviceUid(),
                            device.getPlantId(),
                            device.getTenantId(),
                            device.getChipId(),
                            device.getDeviceKind(),
                            false,
                            device.getConfigVersion()
                    )
            );

            // Reuse the existing SWARM ingestion pipeline.

            mqttTelemetryHandler.handleAuthenticated(
                    topic,
                    payload
            );

        } finally {

            SecurityContextHolder.clearContext();
        }
    }

    private JsonNode parsePayload(String payload) {

        if (payload == null
                || payload.isBlank()
                || payload.length() > 65536) {

            throw new BadRequestException(
                    "Invalid MQTT payload size"
            );
        }

        try {

            JsonNode root = objectMapper.readTree(payload);

            if (root == null || !root.isObject()) {

                throw new BadRequestException(
                        "MQTT payload must be a JSON object"
                );
            }

            return root;

        } catch (BadRequestException ex) {

            throw ex;

        } catch (Exception ex) {

            throw new BadRequestException(
                    "Invalid MQTT JSON payload"
            );
        }
    }

    private void validateIdentity(
            JsonNode root,
            String deviceUid
    ) {

        if (root.has("deviceId")
                && !deviceUid.equals(
                        root.get("deviceId").asText()
                )) {

            throw new UnauthorizedException(
                    "Payload device ID does not match MQTT topic"
            );
        }

        if (root.has("deviceUid")
                && !deviceUid.equals(
                        root.get("deviceUid").asText()
                )) {

            throw new UnauthorizedException(
                    "Payload device UID does not match MQTT topic"
            );
        }

        // Device-centric messages must not supply ownership.

        if (root.has("tenantId") || root.has("plantId")) {

            throw new BadRequestException(
                    "Tenant and plant are managed by the backend"
            );
        }
    }

    private void validateReadings(JsonNode root) {

        JsonNode readings = root.get("readings");

        if (readings == null
                || !readings.isArray()
                || readings.isEmpty()
                || readings.size() > 64) {

            throw new BadRequestException(
                    "Invalid telemetry readings array"
            );
        }

        for (JsonNode reading : readings) {

            if (!reading.isObject()
                    || !reading.hasNonNull("channelId")
                    || reading.get("channelId").asText().isBlank()) {

                throw new BadRequestException(
                        "Each reading requires channelId"
                );
            }

            JsonNode value = reading.get("value");

            if (value == null
                    || !value.isNumber()
                    || !Double.isFinite(value.asDouble())) {

                throw new BadRequestException(
                        "Each reading requires a valid numeric value"
                );
            }
        }
    }
}
