package com.biopower.service;

import com.biopower.exception.BadRequestException;
import com.biopower.model.entity.HardwareInventory;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.model.enums.HardwareStatus;
import com.biopower.mqtt.MosquittoDynamicSecurityService;
import com.biopower.repository.DeviceRepository;
import com.biopower.repository.HardwareInventoryRepository;
import com.biopower.util.DeviceSecretHasher;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Locale;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class HardwareInventoryService {

    private final HardwareInventoryRepository hardwareRepository;

    private final DeviceRepository deviceRepository;

    private final ObjectProvider<MosquittoDynamicSecurityService>
            dynamicSecurityProvider;

    @Value("${biopower.swarm.mqtt-public-host:217.217.249.46}")
    private String mqttPublicHost;

    @Value("${biopower.swarm.mqtt-public-port:8883}")
    private int mqttPublicPort;

    /**
     * Register physical hardware before tenant assignment.
     *
     * IOT = Data Logger
     * PLC = PLC Controller
     */
    @Transactional
    public HardwareRegistrationResult registerHardware(
            DeviceCapability deviceType,
            String chipId,
            String hardwareModel
    ) {

        if (deviceType == null) {
            throw new BadRequestException(
                    "Device type is required"
            );
        }

        MosquittoDynamicSecurityService dynamicSecurity =
                dynamicSecurityProvider.getIfAvailable();

        if (dynamicSecurity == null) {
            throw new IllegalStateException(
                    "MQTT Dynamic Security is not enabled"
            );
        }

        String normalizedChipId = normalizeChipId(chipId);

        String normalizedModel = normalizeModel(hardwareModel);

        if (normalizedChipId != null) {

            if (hardwareRepository.existsByChipId(normalizedChipId)
                    || !deviceRepository.findByChipId(
                            normalizedChipId
                    ).isEmpty()) {

                throw new BadRequestException(
                        "Hardware with this chip ID already exists"
                );
            }
        }

        String deviceUid = generateDeviceUid(deviceType);

        String rawSecret =
                DeviceSecretHasher.generateRawSecret();

        String secretHash =
                DeviceSecretHasher.hash(rawSecret);

        HardwareInventory hardware =
                HardwareInventory.builder()
                        .deviceUid(deviceUid)
                        .chipId(normalizedChipId)
                        .hardwareModel(normalizedModel)
                        .deviceType(deviceType)
                        .status(HardwareStatus.AVAILABLE)
                        .secretHash(secretHash)
                        .build();

        // Validate database insertion before broker provisioning.
        hardware = hardwareRepository.saveAndFlush(hardware);

        // Create MQTT account using the appropriate shared role.
        try {

            dynamicSecurity.provisionHardware(
                    deviceUid,
                    rawSecret,
                    deviceType
            );

        } catch (RuntimeException ex) {

            log.error(
                    "Hardware MQTT provisioning failed for UID {}. "
                            + "Broker reconciliation may be required.",
                    deviceUid
            );

            throw ex;
        }

        // Remove the newly created MQTT account if the
        // surrounding database transaction rolls back.
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCompletion(int status) {

                        if (status == STATUS_ROLLED_BACK) {

                            try {

                                dynamicSecurity.deleteClient(
                                        deviceUid
                                );

                            } catch (RuntimeException ex) {

                                log.error(
                                        "MQTT rollback cleanup failed "
                                                + "for hardware {}",
                                        deviceUid
                                );
                            }
                        }
                    }
                }
        );

        String topicBase =
                MosquittoDynamicSecurityService.hardwareTopicBase(
                        deviceUid
                );

        boolean plc = deviceType == DeviceCapability.PLC;

        log.info(
                "Hardware registered: {} | Type: {}",
                deviceUid,
                deviceType
        );

        return new HardwareRegistrationResult(
                hardware.getId(),
                deviceUid,
                normalizedChipId,
                normalizedModel,
                deviceType,
                HardwareStatus.AVAILABLE,
                mqttPublicHost,
                mqttPublicPort,
                true,
                deviceUid,
                rawSecret,
                topicBase + "/telemetry",
                topicBase + "/status",
                plc ? topicBase + "/plc" : null,
                plc ? topicBase + "/plc/command" : null,
                plc ? topicBase + "/response" : null,
                deviceUid,
                true
        );
    }

    /**
     * Generate a globally unique hardware UID.
     */
    private String generateDeviceUid(
            DeviceCapability deviceType
    ) {

        String prefix =
                deviceType == DeviceCapability.PLC
                        ? "SWARM-PLC-"
                        : "SWARM-DL-";

        String uid;

        do {

            uid = prefix + UUID.randomUUID()
                    .toString()
                    .replace("-", "")
                    .toUpperCase(Locale.ROOT);

        } while (
                hardwareRepository.existsByDeviceUid(uid)
                        || deviceRepository.existsByDeviceUid(uid)
        );

        return uid;
    }

    private String normalizeChipId(String chipId) {

        if (chipId == null || chipId.isBlank()) {
            return null;
        }

        String normalized =
                chipId.trim().toLowerCase(Locale.ROOT);

        if (!normalized.matches("[a-z0-9:_-]{1,32}")) {

            throw new BadRequestException(
                    "Invalid hardware chip ID"
            );
        }

        return normalized;
    }

    private String normalizeModel(String hardwareModel) {

        if (hardwareModel == null || hardwareModel.isBlank()) {
            return null;
        }

        String normalized = hardwareModel.trim();

        if (normalized.length() > 100) {

            throw new BadRequestException(
                    "Hardware model is too long"
            );
        }

        return normalized;
    }

    /**
     * One-time manufacturing configuration.
     *
     * The plaintext secret must never be logged.
     */
    public record HardwareRegistrationResult(

            Long id,
            String deviceUid,
            String chipId,
            String hardwareModel,
            DeviceCapability deviceType,
            HardwareStatus status,

            String mqttBrokerHost,
            int mqttBrokerPort,
            boolean mqttTls,

            String mqttAuthUsername,
            String deviceSecret,

            String mqttTelemetryTopic,
            String mqttStatusTopic,
            String mqttPlcReadTopic,
            String mqttPlcWriteTopic,
            String mqttResponseTopic,

            String qrContent,
            boolean secretShownOnce

    ) {

        @Override
        public String toString() {

            return "HardwareRegistrationResult{"
                    + "id=" + id
                    + ", deviceUid=" + deviceUid
                    + ", deviceType=" + deviceType
                    + ", status=" + status
                    + ", deviceSecret=[REDACTED]"
                    + "}";
        }
    }
}
