// PURPOSE: Expected MQTT JSON generation and telemetry validation for dynamic PLC schemas.
package com.biopower.plc;

import com.biopower.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlcSchemaServiceTest {

    PlcSchemaService service;
    ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        service = new PlcSchemaService(mapper);
    }

    @Test
    void generatesInboundAndOutboundExamplesFromSchema() {
        PlcSchema schema = sampleSchema();
        ObjectNode inbound = service.inboundExample(schema, "PLC-1", 7L);
        assertEquals("PLC-1", inbound.get("deviceId").asText());
        assertEquals("pump-a", inbound.get("equipment").get(0).get("id").asText());
        assertEquals("ON", inbound.get("equipment").get(0).get("status").asText());
        ObjectNode outbound = service.outboundExample(schema, "PLC-1", 7L);
        assertEquals("pump-a", outbound.get("equipment").asText());
        assertEquals("start", outbound.get("commandId").asText());
        assertEquals("ON", outbound.get("status").asText());
    }

    @Test
    void validatesRequiredFieldsAndEnums() throws Exception {
        PlcSchema schema = sampleSchema();
        var ok = mapper.readTree("""
                {"equipment":[{"id":"pump-a","status":"OFF","rpm":1200}]}
                """);
        assertTrue(service.validateTelemetry(schema, ok).isEmpty());
        var bad = mapper.readTree("""
                {"equipment":[{"id":"pump-a","status":"BROKEN"}]}
                """);
        List<String> errors = service.validateTelemetry(schema, bad);
        assertTrue(errors.stream().anyMatch(e -> e.contains("status")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("rpm")));
    }

    @Test
    void rejectsUnknownCommand() {
        assertThrows(BadRequestException.class,
                () -> service.requireCommand(sampleSchema(), "pump-a", "explode"));
    }

    private PlcSchema sampleSchema() {
        PlcSchema schema = new PlcSchema();
        PlcSchema.Equipment eq = new PlcSchema.Equipment();
        eq.setId("pump-a");
        eq.setName("Pump A");
        eq.setType("pump");
        PlcSchema.Field status = new PlcSchema.Field();
        status.setKey("status");
        status.setType("enum");
        status.setRequired(true);
        status.setValues(List.of("ON", "OFF"));
        status.setExample("ON");
        PlcSchema.Field rpm = new PlcSchema.Field();
        rpm.setKey("rpm");
        rpm.setType("number");
        rpm.setRequired(true);
        rpm.setUnit("rpm");
        eq.setFields(List.of(status, rpm));
        PlcSchema.Command start = new PlcSchema.Command();
        start.setId("start");
        start.setLabel("Start");
        start.setPayload(Map.of("status", "ON"));
        eq.setCommands(List.of(start));
        schema.setEquipment(List.of(eq));
        service.validateDefinition(schema);
        return schema;
    }
}
