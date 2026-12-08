// PURPOSE: Unit tests for discovery-driven PLC protocol validation.
package com.biopower.plc;

import com.biopower.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlcProtocolServiceTest {

    PlcProtocolService service;
    ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new PlcProtocolService(mapper);
    }

    @Test
    void validatesDiscoveryRequiresEquipment() throws Exception {
        var bad = mapper.readTree("{\"messageType\":\"DISCOVERY\",\"equipment\":[]}");
        assertFalse(service.validateDiscovery(bad).isEmpty());
        var ok = mapper.readTree("""
                {"messageType":"DISCOVERY","inventoryMode":"FULL","equipment":[{"id":"pump-01","supportedOperations":[]}]}
                """);
        assertTrue(service.validateDiscovery(ok).isEmpty());
    }

    @Test
    void validatesOperationParameters() throws Exception {
        var op = mapper.readTree("""
                {"id":"SET_THRESHOLDS","parameters":[
                  {"key":"startLevel","type":"number","required":true,"min":0,"max":100}
                ]}
                """);
        assertThrows(BadRequestException.class,
                () -> service.validateOperationParameters(op, Map.of()));
        service.validateOperationParameters(op, Map.of("startLevel", 30));
        assertThrows(BadRequestException.class,
                () -> service.validateOperationParameters(op, Map.of("startLevel", 200)));
    }

    @Test
    void commandResultRequiresInReplyTo() throws Exception {
        var bad = mapper.readTree("{\"messageType\":\"COMMAND_RESULT\",\"result\":\"EXECUTED\"}");
        assertTrue(service.validateCommandResult(bad).stream().anyMatch(e -> e.contains("inReplyTo")));
    }

    @Test
    void protocolExamplesArePlcNotIotReadings() {
        var discovery = service.discoveryExample("PLC-001", 7L);
        assertEquals("DISCOVERY", discovery.get("messageType").asText());
        assertEquals("2.0", discovery.get("schemaVersion").asText());
        assertFalse(discovery.has("readings"));
        var telemetry = service.telemetryExample("PLC-001", 7L);
        assertEquals("TELEMETRY", telemetry.get("messageType").asText());
        assertFalse(telemetry.has("readings"));
        var command = service.commandExample("PLC-001", 7L);
        assertEquals("COMMAND", command.get("messageType").asText());
        assertFalse(command.has("readings"));
        var result = service.commandResultExample("PLC-001", 7L);
        assertEquals("COMMAND_RESULT", result.get("messageType").asText());
        assertEquals("cmd-001", result.get("inReplyTo").asText());
        assertFalse(result.has("readings"));
    }
}
