// PURPOSE: Configurable PLC telemetry/command schema stored as JSONB (not hardcoded equipment).
package com.biopower.plc;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class PlcSchema {
    private int schemaVersion = 1;
    private List<Equipment> equipment = new ArrayList<>();

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Equipment {
        private String id;
        private String name;
        private String type;
        private List<Field> fields = new ArrayList<>();
        private List<Command> commands = new ArrayList<>();
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Field {
        private String key;
        private String type;
        private String unit;
        private boolean required;
        private List<String> values = new ArrayList<>();
        private Object example;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Command {
        private String id;
        private String label;
        private Map<String, Object> payload = new LinkedHashMap<>();
    }
}
