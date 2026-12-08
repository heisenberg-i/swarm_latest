// PURPOSE: Automated test covering SWARM PlcCommandService authorization and payload construction.
package com.biopower.service;

import com.biopower.dto.request.PlcCommandRequest;
import com.biopower.dto.response.PlcCommandResponse;
import com.biopower.exception.BadRequestException;
import com.biopower.model.entity.Device;
import com.biopower.model.entity.Plant;
import com.biopower.model.entity.PlcCommand;
import com.biopower.model.entity.PlcEquipment;
import com.biopower.model.enums.DeviceKind;
import com.biopower.model.enums.DeviceLifecycle;
import com.biopower.model.enums.PlcCommandState;
import com.biopower.mqtt.MqttBrokerProperties;
import com.biopower.mqtt.MqttCommandPublisher;
import com.biopower.plc.PlcProtocolService;
import com.biopower.repository.DeviceRepository;
import com.biopower.repository.PlantRepository;
import com.biopower.repository.PlcCommandRepository;
import com.biopower.repository.PlcEquipmentRepository;
import com.biopower.security.UserPrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlcCommandServiceTest {

    @Mock PlantAccessService plantAccessService;
    @Mock PlantRepository plantRepository;
    @Mock DeviceRepository deviceRepository;
    @Mock PlcEquipmentRepository plcEquipmentRepository;
    @Mock PlcCommandRepository plcCommandRepository;
    @Mock MqttCommandPublisher mqttCommandPublisher;
    @Mock MqttBrokerProperties mqttBrokerProperties;
    @Mock DevicePayloadConfigService devicePayloadConfigService;

    ObjectMapper objectMapper = new ObjectMapper();
    PlcCommandService service;

    UUID tenantId;
    UserPrincipal admin;
    Plant plant;
    Device device;
    PlcEquipment equipment;

    @BeforeEach
    void setUp() {
        service = new PlcCommandService(
                plantAccessService,
                plantRepository,
                deviceRepository,
                plcEquipmentRepository,
                plcCommandRepository,
                mqttCommandPublisher,
                mqttBrokerProperties,
                new PlcProtocolService(objectMapper),
                devicePayloadConfigService,
                objectMapper);
        tenantId = UUID.fromString("00000000-0000-4000-8000-000000000003");
        admin = new UserPrincipal(1L, "Admin", "admin@example.com", "x",
                List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")),
                true, List.of(7L), List.of(), tenantId);
        plant = Plant.builder().plantId(7L).plantName("A1").plcEnabled(true).build();
        device = Device.builder()
                .id(11L)
                .plantId(7L)
                .tenantId(tenantId)
                .deviceUid("SWARM-HUB-ABCD")
                .deviceName("Hub")
                .deviceKind(DeviceKind.ESP_HUB)
                .lifecycle(DeviceLifecycle.ACTIVE)
                .build();
        ObjectNode caps = objectMapper.createObjectNode();
        caps.putArray("supportedOperations");
        equipment = PlcEquipment.builder()
                .id(5L)
                .tenantId(tenantId)
                .plantId(7L)
                .deviceId(11L)
                .equipment("motor")
                .reportedStatus("ON")
                .present(true)
                .capabilities(caps)
                .build();
        lenient().when(plantAccessService.isSuperAdmin(admin)).thenReturn(true);
        lenient().when(plcCommandRepository.findAll()).thenReturn(List.of());
    }

    @Test
    void publishFailureDoesNotChangeReportedStatus() {
        when(plantRepository.findById(7L)).thenReturn(Optional.of(plant));
        when(deviceRepository.findById(11L)).thenReturn(Optional.of(device));
        when(plcEquipmentRepository.findByDeviceIdAndEquipment(11L, "motor")).thenReturn(Optional.of(equipment));
        when(plcCommandRepository.save(any())).thenAnswer(inv -> {
            PlcCommand cmd = inv.getArgument(0);
            if (cmd.getId() == null) {
                cmd.setId(88L);
            }
            return cmd;
        });
        when(mqttBrokerProperties.getPlcWriteTopicTemplate())
                .thenReturn("swarm/v1/{tenantId}/{plantId}/{deviceUid}/plc/command");
        when(mqttCommandPublisher.publish(any(), any()))
                .thenReturn(new MqttCommandPublisher.Result(false, "MQTT is disabled (MQTT_ENABLED=false). Command was not published."));

        PlcCommandRequest request = new PlcCommandRequest();
        request.setPlantId(7L);
        request.setDeviceId(11L);
        request.setEquipment("motor");
        request.setStatus("OFF");

        PlcCommandResponse response = service.sendCommand(request, admin);
        assertEquals("ON", response.getReportedStatus());
        assertEquals("OFF", response.getRequestedStatus());
        assertEquals(PlcCommandState.PUBLISH_FAILED, response.getCommandState());
        assertFalse(response.isPublished());
        assertTrue(response.getWriteTopic().contains("/plc/command"));
        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(mqttCommandPublisher).publish(eq(response.getWriteTopic()), payload.capture());
        assertTrue(payload.getValue().contains("\"equipment\":\"motor\"")
                || payload.getValue().contains("\"equipmentId\":\"motor\""));
        assertTrue(payload.getValue().contains("\"messageType\":\"COMMAND\""));
        assertFalse(payload.getValue().contains("gpio"));
    }

    @Test
    void disabledPlcRejectsCommands() {
        plant.setPlcEnabled(false);
        when(plantRepository.findById(7L)).thenReturn(Optional.of(plant));
        PlcCommandRequest request = new PlcCommandRequest();
        request.setPlantId(7L);
        request.setDeviceId(11L);
        request.setEquipment("motor");
        request.setStatus("OFF");
        assertThrows(AccessDeniedException.class, () -> service.sendCommand(request, admin));
        verify(mqttCommandPublisher, never()).publish(any(), any());
    }

    @Test
    void unknownEquipmentIsRejected() {
        when(plantRepository.findById(7L)).thenReturn(Optional.of(plant));
        when(deviceRepository.findById(11L)).thenReturn(Optional.of(device));
        when(plcEquipmentRepository.findByDeviceIdAndEquipment(11L, "motor")).thenReturn(Optional.empty());
        PlcCommandRequest request = new PlcCommandRequest();
        request.setPlantId(7L);
        request.setDeviceId(11L);
        request.setEquipment("motor");
        request.setStatus("OFF");
        assertThrows(BadRequestException.class, () -> service.sendCommand(request, admin));
    }

    @Test
    void rejectsUnsupportedAdvertisedOperation() throws Exception {
        ObjectNode caps = objectMapper.createObjectNode();
        var ops = caps.putArray("supportedOperations");
        var start = ops.addObject();
        start.put("id", "START");
        start.putArray("parameters");
        equipment.setCapabilities(caps);
        when(plantRepository.findById(7L)).thenReturn(Optional.of(plant));
        when(deviceRepository.findById(11L)).thenReturn(Optional.of(device));
        when(plcEquipmentRepository.findByDeviceIdAndEquipment(11L, "motor")).thenReturn(Optional.of(equipment));

        PlcCommandRequest request = new PlcCommandRequest();
        request.setPlantId(7L);
        request.setDeviceId(11L);
        request.setEquipment("motor");
        request.setOperationId("EXPLODE");
        assertThrows(BadRequestException.class, () -> service.sendCommand(request, admin));
    }
}
