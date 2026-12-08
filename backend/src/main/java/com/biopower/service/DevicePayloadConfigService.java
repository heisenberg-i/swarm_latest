// PURPOSE: Persist versioned PLC MQTT schemas and generate expected JSON payloads.
package com.biopower.service;

import com.biopower.dto.request.PlcPayloadConfigRequest;
import com.biopower.dto.response.MqttMessageResponse;
import com.biopower.dto.response.PlcPayloadConfigResponse;
import com.biopower.exception.BadRequestException;
import com.biopower.exception.ResourceNotFoundException;
import com.biopower.model.entity.Device;
import com.biopower.model.entity.DevicePayloadConfig;
import com.biopower.model.entity.MqttMessage;
import com.biopower.model.enums.DeviceCapability;
import com.biopower.plc.PlcSchema;
import com.biopower.plc.PlcSchemaService;
import com.biopower.repository.DevicePayloadConfigRepository;
import com.biopower.repository.DeviceRepository;
import com.biopower.repository.MqttMessageRepository;
import com.biopower.security.UserPrincipal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DevicePayloadConfigService {

    private final PlantAccessService plantAccessService;
    private final DeviceRepository deviceRepository;
    private final DevicePayloadConfigRepository payloadConfigRepository;
    private final MqttMessageRepository mqttMessageRepository;
    private final PlcSchemaService plcSchemaService;
    private final ObjectMapper objectMapper;

    @Transactional(readOnly = true)
    public PlcPayloadConfigResponse getActive(UserPrincipal principal, Long deviceId) {
        Device device = requirePlcConfigurableDevice(principal, deviceId);
        DevicePayloadConfig active = payloadConfigRepository
                .findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(deviceId)
                .orElse(null);
        return toResponse(device, active);
    }

    @Transactional
    public PlcPayloadConfigResponse save(UserPrincipal principal, Long deviceId, PlcPayloadConfigRequest request) {
        Device device = requirePlcConfigurableDevice(principal, deviceId);
        PlcSchema schema = plcSchemaService.parse(request.getSchemaJson());
        JsonNode schemaJson = objectMapper.valueToTree(schema);
        JsonNode inbound = plcSchemaService.inboundExample(schema, device.getDeviceUid(), device.getPlantId());
        JsonNode outbound = plcSchemaService.outboundExample(schema, device.getDeviceUid(), device.getPlantId());

        payloadConfigRepository.findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(deviceId)
                .ifPresent(current -> {
                    current.setActive(false);
                    payloadConfigRepository.save(current);
                });
        int nextVersion = payloadConfigRepository.countByDeviceId(deviceId) + 1;
        DevicePayloadConfig saved = payloadConfigRepository.save(DevicePayloadConfig.builder()
                .deviceId(device.getId())
                .tenantId(device.getTenantId())
                .plantId(device.getPlantId())
                .version(nextVersion)
                .active(true)
                .schemaJson(schemaJson)
                .inboundExample(inbound)
                .outboundExample(outbound)
                .createdBy(principal.getId())
                .build());
        device.setConfigVersion(nextVersion);
        deviceRepository.save(device);
        return toResponse(device, saved);
    }

    @Transactional(readOnly = true)
    public PlcPayloadConfigResponse preview(UserPrincipal principal, Long deviceId, JsonNode schemaJson) {
        Device device = requirePlcConfigurableDevice(principal, deviceId);
        PlcSchema schema = plcSchemaService.parse(schemaJson);
        DevicePayloadConfig active = payloadConfigRepository
                .findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(deviceId)
                .orElse(null);
        return PlcPayloadConfigResponse.builder()
                .deviceId(device.getId())
                .deviceUid(device.getDeviceUid())
                .deviceKind(device.getDeviceKind() == null ? null : device.getDeviceKind().name())
                .capability(DeviceCapability.of(device.getDeviceKind()).name())
                .plantId(device.getPlantId())
                .version(active == null ? 0 : active.getVersion())
                .active(true)
                .schemaJson(objectMapper.valueToTree(schema))
                .inboundExample(plcSchemaService.inboundExample(schema, device.getDeviceUid(), device.getPlantId()))
                .outboundExample(plcSchemaService.outboundExample(schema, device.getDeviceUid(), device.getPlantId()))
                .versions(payloadConfigRepository.findByDeviceIdOrderByVersionDesc(deviceId)
                        .stream().map(DevicePayloadConfig::getVersion).toList())
                .build();
    }

    @Transactional(readOnly = true)
    public List<MqttMessageResponse> recentMessages(UserPrincipal principal, Long deviceId) {
        requirePlcConfigurableDevice(principal, deviceId);
        return mqttMessageRepository.findTop20ByDeviceIdOrderByReceivedAtDesc(deviceId).stream()
                .map(this::toMessage)
                .toList();
    }

    public DevicePayloadConfig activeConfig(Long deviceId) {
        return payloadConfigRepository.findFirstByDeviceIdAndActiveTrueOrderByVersionDesc(deviceId).orElse(null);
    }

    public void log(Device device, String direction, String topic, JsonNode payload, boolean valid,
                    String error, Integer configVersion) {
        mqttMessageRepository.save(MqttMessage.builder()
                .tenantId(device == null ? null : device.getTenantId())
                .plantId(device == null ? null : device.getPlantId())
                .deviceId(device == null ? null : device.getId())
                .deviceUid(device == null ? null : device.getDeviceUid())
                .direction(direction)
                .topic(topic)
                .payload(payload)
                .valid(valid)
                .errorDetail(trim(error))
                .configVersion(configVersion)
                .build());
    }

    private Device requirePlcConfigurableDevice(UserPrincipal principal, Long deviceId) {
        if (!plantAccessService.isSuperAdmin(principal)) {
            throw new AccessDeniedException("Only Super Admin can configure PLC payloads");
        }
        plantAccessService.assertPlantAppUser(principal);
        Device device = deviceRepository.findById(deviceId)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + deviceId));
        plantAccessService.assertCanAccessDevice(principal, device);
        if (principal.getCompanyId() != null && device.getTenantId() != null
                && !principal.getCompanyId().equals(device.getTenantId())) {
            throw new AccessDeniedException("You do not have access to this device");
        }
        if (DeviceCapability.of(device.getDeviceKind()) != DeviceCapability.PLC
                && device.getDeviceKind() != com.biopower.model.enums.DeviceKind.ESP_HUB) {
            throw new BadRequestException("Payload schema configuration is only available for PLC devices");
        }
        return device;
    }

    private PlcPayloadConfigResponse toResponse(Device device, DevicePayloadConfig config) {
        PlcSchema schema = config == null
                ? plcSchemaService.parse(null)
                : plcSchemaService.parse(config.getSchemaJson());
        JsonNode inbound = config != null && config.getInboundExample() != null
                ? config.getInboundExample()
                : plcSchemaService.inboundExample(schema, device.getDeviceUid(), device.getPlantId());
        JsonNode outbound = config != null && config.getOutboundExample() != null
                ? config.getOutboundExample()
                : plcSchemaService.outboundExample(schema, device.getDeviceUid(), device.getPlantId());
        return PlcPayloadConfigResponse.builder()
                .deviceId(device.getId())
                .deviceUid(device.getDeviceUid())
                .deviceKind(device.getDeviceKind() == null ? null : device.getDeviceKind().name())
                .capability(DeviceCapability.of(device.getDeviceKind()).name())
                .plantId(device.getPlantId())
                .version(config == null ? 0 : config.getVersion())
                .active(config != null && config.isActive())
                .schemaJson(config == null ? objectMapper.valueToTree(schema) : config.getSchemaJson())
                .inboundExample(inbound)
                .outboundExample(outbound)
                .versions(payloadConfigRepository.findByDeviceIdOrderByVersionDesc(device.getId())
                        .stream().map(DevicePayloadConfig::getVersion).toList())
                .createdAt(config == null ? null : config.getCreatedAt())
                .build();
    }

    private MqttMessageResponse toMessage(MqttMessage row) {
        return MqttMessageResponse.builder()
                .id(row.getId())
                .direction(row.getDirection())
                .topic(row.getTopic())
                .payload(row.getPayload())
                .valid(row.isValid())
                .errorDetail(row.getErrorDetail())
                .configVersion(row.getConfigVersion())
                .receivedAt(row.getReceivedAt())
                .build();
    }

    private static String trim(String error) {
        if (error == null) {
            return null;
        }
        return error.length() > 1024 ? error.substring(0, 1024) : error;
    }
}
