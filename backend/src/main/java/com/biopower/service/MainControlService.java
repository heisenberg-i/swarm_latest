// PURPOSE: Super Admin Main Control: PLC enablement plus read-only IoT MQTT snapshot.
package com.biopower.service;

import com.biopower.dto.response.MainControlResponse;
import com.biopower.dto.response.PlantResponse;
import com.biopower.exception.ResourceNotFoundException;
import com.biopower.model.entity.Plant;
import com.biopower.mqtt.MqttBrokerProperties;
import com.biopower.mqtt.MqttConnectionHealth;
import com.biopower.repository.PlantRepository;
import com.biopower.repository.PlcEquipmentRepository;
import com.biopower.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MainControlService {

    private static final String PLACEHOLDER_NOTE =
            "PLACEHOLDER — NOT A LIVE BROKER ADDRESS. Replace MQTT_PLC_READ_TOPIC and "
                    + "MQTT_PLC_WRITE_TOPIC_TEMPLATE when the production broker is hosted. "
                    + "Existing IoT topic MQTT_SWARM_TOPIC is unchanged.";

    private final PlantAccessService plantAccessService;
    private final PlantService plantService;
    private final PlantRepository plantRepository;
    private final PlcEquipmentRepository plcEquipmentRepository;
    private final MqttBrokerProperties mqttBrokerProperties;
    private final MqttConnectionHealth mqttConnectionHealth;

    @Transactional(readOnly = true)
    public MainControlResponse snapshot(UserPrincipal principal) {
        assertSuperAdmin(principal);
        List<Long> plantIds = plantAccessService.resolveAccessiblePlantIds(principal);
        List<MainControlResponse.PlantToggle> plants = plantRepository.findByPlantIdIn(plantIds).stream()
                .map(plant -> MainControlResponse.PlantToggle.builder()
                        .plantId(plant.getPlantId())
                        .plantName(plant.getPlantName())
                        .plcEnabled(plant.isPlcEnabled())
                        .hmiEnabled(plant.isHmiEnabled())
                        .plcEquipmentCount(plcEquipmentRepository.findByPlantIdOrderByEquipmentAsc(plant.getPlantId()).size())
                        .build())
                .toList();

        return MainControlResponse.builder()
                .iot(MainControlResponse.IotSnapshot.builder()
                        .mqttEnabled(mqttBrokerProperties.isEnabled())
                        .mqttConfigured(mqttConnectionHealth.isConfigured())
                        .mqttConnected(mqttBrokerProperties.isEnabled() && mqttConnectionHealth.isConnected())
                        .brokerUrl(mqttBrokerProperties.getBrokerUrl())
                        .swarmTopicPattern(mqttBrokerProperties.getSwarmTopic())
                        .legacyTopicPattern(mqttBrokerProperties.getLegacyTopic())
                        .lastError(mqttConnectionHealth.getLastError())
                        .messagesReceived(mqttConnectionHealth.getMessagesReceived())
                        .build())
                .mqttPlaceholders(MainControlResponse.MqttPlaceholders.builder()
                        .placeholder(true)
                        .plcReadTopic(mqttBrokerProperties.getPlcReadTopic())
                        .plcWriteTopicTemplate(mqttBrokerProperties.getPlcWriteTopicTemplate())
                        .note(PLACEHOLDER_NOTE)
                        .build())
                .plants(plants)
                .build();
    }

    @Transactional
    public PlantResponse setPlcEnabled(Long plantId, boolean enabled, UserPrincipal principal) {
        assertSuperAdmin(principal);
        plantAccessService.assertCanAccessPlant(principal, plantId);
        Plant plant = plantRepository.findById(plantId)
                .orElseThrow(() -> new ResourceNotFoundException("Plant not found: " + plantId));
        plant.setPlcEnabled(enabled);
        plantRepository.save(plant);
        return plantService.getPlantById(plant.getPlantId());
    }

    private void assertSuperAdmin(UserPrincipal principal) {
        if (!plantAccessService.isSuperAdmin(principal)) {
            throw new AccessDeniedException("Only Super Admin can access Main Control");
        }
        plantAccessService.assertPlantAppUser(principal);
    }
}
