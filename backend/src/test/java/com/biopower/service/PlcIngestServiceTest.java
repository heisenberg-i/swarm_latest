// PURPOSE: Automated test covering SWARM PlcIngestService discovery and telemetry.
package com.biopower.service;

import com.biopower.exception.UnauthorizedException;
import com.biopower.model.entity.Device;
import com.biopower.model.entity.PlcCommand;
import com.biopower.model.entity.PlcEquipment;
import com.biopower.model.enums.DeviceKind;
import com.biopower.model.enums.DeviceLifecycle;
import com.biopower.model.enums.IngestTransport;
import com.biopower.model.enums.PlcCommandState;
import com.biopower.plc.PlcProtocolService;
import com.biopower.repository.DeviceRepository;
import com.biopower.repository.PlcCommandRepository;
import com.biopower.repository.PlcEquipmentRepository;
import com.biopower.security.DevicePrincipal;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PlcIngestServiceTest {

    @Mock DeviceRepository deviceRepository;
    @Mock PlcEquipmentRepository plcEquipmentRepository;
    @Mock PlcCommandRepository plcCommandRepository;

    PlcIngestService service;
    ObjectMapper objectMapper = new ObjectMapper();
    Device device;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        service = new PlcIngestService(
                deviceRepository,
                plcEquipmentRepository,
                plcCommandRepository,
                new PlcProtocolService(objectMapper),
                objectMapper);
        device = Device.builder()
                .id(11L)
                .plantId(7L)
                .tenantId(UUID.fromString("00000000-0000-4000-8000-000000000003"))
                .deviceUid("SWARM-HUB-ABCD")
                .deviceName("Hub")
                .deviceKind(DeviceKind.ESP_HUB)
                .lifecycle(DeviceLifecycle.ACTIVE)
                .build();
        SecurityContextHolder.getContext().setAuthentication(new DevicePrincipal(
                device.getId(), device.getDeviceUid(), device.getPlantId(), device.getTenantId(),
                "abcd", DeviceKind.ESP_HUB, false, 1));
        lenient().when(deviceRepository.findById(11L)).thenReturn(Optional.of(device));
    }

    private void stubPersist() {
        when(plcEquipmentRepository.findByDeviceIdAndEquipment(11L, "motor")).thenReturn(Optional.empty());
        when(plcEquipmentRepository.save(any())).thenAnswer(inv -> {
            PlcEquipment row = inv.getArgument(0);
            if (row.getId() == null) {
                row.setId(99L);
            }
            return row;
        });
        when(deviceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void storesReportedStatusFromPayload() {
        stubPersist();
        PlcEquipment saved = service.ingest(PlcIngestService.Report.builder()
                .transport(IngestTransport.MQTT)
                .plantId(7L)
                .deviceUid("SWARM-HUB-ABCD")
                .equipment("Motor")
                .status("on")
                .topic("swarm/v1/_/7/SWARM-HUB-ABCD/plc")
                .build());
        assertEquals("motor", saved.getEquipment());
        assertEquals("ON", saved.getReportedStatus());
        assertNotNull(saved.getReportedAt());
        verify(deviceRepository).save(device);
    }

    @Test
    void clearsPendingWhenReportedStatusMatches() {
        PlcEquipment existing = PlcEquipment.builder()
                .id(5L)
                .tenantId(device.getTenantId())
                .plantId(7L)
                .deviceId(11L)
                .equipment("motor")
                .reportedStatus("OFF")
                .pendingStatus("ON")
                .pendingCommandId(44L)
                .build();
        when(deviceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(plcEquipmentRepository.findByDeviceIdAndEquipment(11L, "motor")).thenReturn(Optional.of(existing));
        when(plcEquipmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(plcCommandRepository.findById(44L)).thenReturn(Optional.of(PlcCommand.builder()
                .id(44L)
                .commandState(PlcCommandState.PUBLISHED)
                .equipment("motor")
                .requestedStatus("ON")
                .deviceId(11L)
                .plantId(7L)
                .tenantId(device.getTenantId())
                .messageId("plc-1")
                .build()));

        PlcEquipment saved = service.ingest(PlcIngestService.Report.builder()
                .equipment("motor")
                .status("ON")
                .build());
        assertNull(saved.getPendingStatus());
        assertNull(saved.getPendingCommandId());
        ArgumentCaptor<PlcCommand> captor = ArgumentCaptor.forClass(PlcCommand.class);
        verify(plcCommandRepository).save(captor.capture());
        assertEquals(PlcCommandState.EXECUTED, captor.getValue().getCommandState());
    }

    @Test
    void rejectsPlantMismatch() {
        assertThrows(UnauthorizedException.class, () -> service.ingest(PlcIngestService.Report.builder()
                .plantId(99L)
                .equipment("motor")
                .status("ON")
                .build()));
        verify(plcEquipmentRepository, never()).save(any());
    }

    @Test
    void discoveryStoresCapabilities() throws Exception {
        when(plcEquipmentRepository.findByDeviceIdAndEquipment(eq(11L), any())).thenReturn(Optional.empty());
        when(plcEquipmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(deviceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(plcEquipmentRepository.findByPlantIdOrderByEquipmentAsc(7L)).thenReturn(java.util.List.of());

        var root = objectMapper.readTree("""
                {
                  "schemaVersion":"2.0",
                  "messageType":"DISCOVERY",
                  "inventoryMode":"FULL",
                  "inventoryVersion":3,
                  "equipment":[
                    {
                      "id":"pump-01",
                      "name":"Water Pump",
                      "type":"pump",
                      "capabilityVersion":1,
                      "supportedOperations":[{"id":"START","label":"Start","parameters":[]}]
                    }
                  ]
                }
                """);
        service.ingestPayload(device, root, "swarm/v1/t/7/SWARM-HUB-ABCD/plc");
        ArgumentCaptor<PlcEquipment> captor = ArgumentCaptor.forClass(PlcEquipment.class);
        verify(plcEquipmentRepository).save(captor.capture());
        assertEquals("pump-01", captor.getValue().getEquipment());
        assertEquals("Water Pump", captor.getValue().getName());
        assertEquals(Integer.valueOf(1), captor.getValue().getCapabilityVersion());
        assertTrue(captor.getValue().isPresent());
        assertNotNull(captor.getValue().getCapabilities());
    }

    @Test
    void commandResultCorrelatesAndUpdatesState() throws Exception {
        PlcCommand cmd = PlcCommand.builder()
                .id(9L)
                .deviceId(11L)
                .plantId(7L)
                .tenantId(device.getTenantId())
                .equipment("motor-01")
                .requestedStatus("START")
                .messageId("cmd-20001")
                .commandState(PlcCommandState.PUBLISHED)
                .build();
        PlcEquipment eq = PlcEquipment.builder()
                .id(3L)
                .deviceId(11L)
                .plantId(7L)
                .tenantId(device.getTenantId())
                .equipment("motor-01")
                .pendingCommandId(9L)
                .pendingStatus("START")
                .build();
        when(plcCommandRepository.findByMessageId("cmd-20001")).thenReturn(Optional.of(cmd));
        when(plcCommandRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(plcEquipmentRepository.findByDeviceIdAndEquipment(11L, "motor-01")).thenReturn(Optional.of(eq));
        when(plcEquipmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(deviceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        var root = objectMapper.readTree("""
                {
                  "schemaVersion":"2.0",
                  "messageType":"COMMAND_RESULT",
                  "inReplyTo":"cmd-20001",
                  "equipmentId":"motor-01",
                  "result":"EXECUTED",
                  "actualState":{"controlMode":"MANUAL","status":"RUNNING"}
                }
                """);
        service.ingestPayload(device, root, "topic");
        assertEquals(PlcCommandState.EXECUTED, cmd.getCommandState());
        assertEquals("RUNNING", eq.getReportedStatus());
        assertEquals("MANUAL", eq.getControlMode());
        assertNull(eq.getPendingStatus());
    }
}
