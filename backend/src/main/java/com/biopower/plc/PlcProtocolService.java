// PURPOSE: Validate discovery-driven PLC message shapes and advertised operation parameters.
package com.biopower.plc;

import com.biopower.exception.BadRequestException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class PlcProtocolService {

    public static final String PROTOCOL_V2 = "2.0";

    private final ObjectMapper objectMapper;

    public PlcProtocolService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ObjectNode discoveryExample(String deviceUid, Long plantId) {
        ObjectNode root = envelope(deviceUid, plantId, "discovery-001");
        root.put("messageType", "DISCOVERY");
        root.put("inventoryMode", "FULL");
        root.put("inventoryVersion", 1);
        ArrayNode equipment = root.putArray("equipment");
        ObjectNode item = equipment.addObject();
        item.put("id", "equipment-01");
        item.put("name", "Example Equipment");
        item.put("type", "generic");
        item.put("capabilityVersion", 1);
        ArrayNode ops = item.putArray("supportedOperations");
        ObjectNode op = ops.addObject();
        op.put("id", "SET_MODE");
        op.put("label", "Change Mode");
        op.put("description", "Advertised by the PLC — not configured in SWARM");
        ArrayNode params = op.putArray("parameters");
        ObjectNode mode = params.addObject();
        mode.put("key", "controlMode");
        mode.put("label", "Control Mode");
        mode.put("type", "enum");
        mode.put("required", true);
        mode.putArray("values").add("AUTO").add("MANUAL");
        return root;
    }

    public ObjectNode telemetryExample(String deviceUid, Long plantId) {
        ObjectNode root = envelope(deviceUid, plantId, "telemetry-001");
        root.put("messageType", "TELEMETRY");
        root.put("timestamp", "2026-12-08T10:00:05Z");
        ArrayNode equipment = root.putArray("equipment");
        ObjectNode item = equipment.addObject();
        item.put("id", "equipment-01");
        item.put("controlMode", "AUTO");
        item.put("status", "RUNNING");
        ObjectNode parameters = item.putObject("parameters");
        ObjectNode example = parameters.putObject("exampleParam");
        example.put("value", 0);
        example.put("unit", "");
        example.put("dataType", "number");
        return root;
    }

    public ObjectNode commandExample(String deviceUid, Long plantId) {
        ObjectNode root = envelope(deviceUid, plantId, "cmd-001");
        root.put("messageType", "COMMAND");
        root.put("expiresAt", "2026-12-08T10:00:30Z");
        root.put("equipmentId", "equipment-01");
        root.put("equipment", "equipment-01");
        root.put("commandId", "SET_MODE");
        root.put("status", "SET_MODE");
        ObjectNode operation = root.putObject("operation");
        operation.put("id", "SET_MODE");
        operation.putObject("parameters").put("controlMode", "MANUAL");
        return root;
    }

    public ObjectNode commandResultExample(String deviceUid, Long plantId) {
        ObjectNode root = envelope(deviceUid, plantId, "result-001");
        root.put("messageType", "COMMAND_RESULT");
        root.put("inReplyTo", "cmd-001");
        root.put("equipmentId", "equipment-01");
        root.put("operationId", "SET_MODE");
        root.put("result", "EXECUTED");
        ObjectNode actual = root.putObject("actualState");
        actual.put("controlMode", "MANUAL");
        actual.put("status", "RUNNING");
        root.putNull("error");
        return root;
    }

    private ObjectNode envelope(String deviceUid, Long plantId, String messageId) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("schemaVersion", PROTOCOL_V2);
        if (deviceUid != null) {
            root.put("deviceId", deviceUid);
        }
        if (plantId != null) {
            root.put("plantId", plantId);
        }
        root.put("messageId", messageId);
        root.put("timestamp", "2026-12-08T10:00:00Z");
        return root;
    }

    public String messageType(JsonNode root) {
        if (root == null || !root.hasNonNull("messageType")) {
            return null;
        }
        return root.get("messageType").asText().trim().toUpperCase(Locale.ROOT);
    }

    public boolean isV2(JsonNode root) {
        if (root == null || !root.hasNonNull("schemaVersion")) {
            return false;
        }
        String v = root.get("schemaVersion").asText().trim();
        return v.startsWith("2");
    }

    public List<String> validateDiscovery(JsonNode root) {
        List<String> errors = new ArrayList<>();
        if (root == null || !root.isObject()) {
            errors.add("Discovery payload must be a JSON object");
            return errors;
        }
        JsonNode equipment = root.get("equipment");
        if (equipment == null || !equipment.isArray() || equipment.isEmpty()) {
            errors.add("DISCOVERY requires a non-empty equipment array");
            return errors;
        }
        String inventoryMode = text(root, "inventoryMode");
        if (inventoryMode != null
                && !"FULL".equalsIgnoreCase(inventoryMode)
                && !"PARTIAL".equalsIgnoreCase(inventoryMode)) {
            errors.add("inventoryMode must be FULL or PARTIAL");
        }
        for (JsonNode item : equipment) {
            String id = equipmentId(item);
            if (id == null) {
                errors.add("Each discovery equipment item requires id");
                continue;
            }
            JsonNode ops = item.get("supportedOperations");
            if (ops != null && !ops.isArray()) {
                errors.add(id + ".supportedOperations must be an array");
            }
        }
        return errors;
    }

    public List<String> validateTelemetry(JsonNode root) {
        List<String> errors = new ArrayList<>();
        List<JsonNode> items = extractEquipmentNodes(root);
        if (items.isEmpty()) {
            errors.add("TELEMETRY requires equipment objects");
            return errors;
        }
        for (JsonNode item : items) {
            if (equipmentId(item) == null) {
                errors.add("Each telemetry equipment item requires id");
            }
        }
        return errors;
    }

    public List<String> validateCommandResult(JsonNode root) {
        List<String> errors = new ArrayList<>();
        if (text(root, "inReplyTo") == null) {
            errors.add("COMMAND_RESULT requires inReplyTo");
        }
        String result = text(root, "result");
        if (result == null) {
            errors.add("COMMAND_RESULT requires result");
        } else {
            String upper = result.toUpperCase(Locale.ROOT);
            if (!List.of("ACCEPTED", "REJECTED", "EXECUTED", "FAILED").contains(upper)) {
                errors.add("result must be ACCEPTED, REJECTED, EXECUTED, or FAILED");
            }
        }
        return errors;
    }

    public JsonNode findOperation(JsonNode capabilities, String operationId) {
        if (capabilities == null || operationId == null || operationId.isBlank()) {
            return null;
        }
        JsonNode ops = capabilities.get("supportedOperations");
        if (ops == null && capabilities.isArray()) {
            ops = capabilities;
        }
        if (ops == null || !ops.isArray()) {
            return null;
        }
        for (JsonNode op : ops) {
            if (op.hasNonNull("id") && operationId.equalsIgnoreCase(op.get("id").asText())) {
                return op;
            }
        }
        return null;
    }

    public void validateOperationParameters(JsonNode operation, Map<String, Object> parameters) {
        if (operation == null) {
            throw new BadRequestException("Unknown operation for this equipment");
        }
        JsonNode defs = operation.get("parameters");
        if (defs == null || !defs.isArray()) {
            return;
        }
        Map<String, Object> values = parameters == null ? Map.of() : parameters;
        for (JsonNode def : defs) {
            String key = text(def, "key");
            if (key == null) {
                continue;
            }
            boolean required = def.path("required").asBoolean(false);
            Object raw = values.get(key);
            if (raw == null || (raw instanceof String s && s.isBlank())) {
                if (required) {
                    throw new BadRequestException("Missing required parameter: " + key);
                }
                continue;
            }
            String type = text(def, "type");
            if (type == null) {
                type = "string";
            }
            switch (type.toLowerCase(Locale.ROOT)) {
                case "number" -> {
                    double n = toDouble(raw, key);
                    checkRange(def, n, key);
                }
                case "integer" -> {
                    long n = toLong(raw, key);
                    checkRange(def, n, key);
                }
                case "boolean" -> {
                    if (!(raw instanceof Boolean) && !"true".equalsIgnoreCase(String.valueOf(raw))
                            && !"false".equalsIgnoreCase(String.valueOf(raw))) {
                        throw new BadRequestException(key + " must be a boolean");
                    }
                }
                case "enum" -> {
                    JsonNode allowed = def.get("values");
                    if (allowed != null && allowed.isArray()) {
                        boolean ok = false;
                        for (JsonNode v : allowed) {
                            if (String.valueOf(raw).equalsIgnoreCase(v.asText())) {
                                ok = true;
                                break;
                            }
                        }
                        if (!ok) {
                            throw new BadRequestException(key + " must be one of the advertised enum values");
                        }
                    }
                }
                default -> {
                    if (def.has("maxLength") && String.valueOf(raw).length() > def.get("maxLength").asInt()) {
                        throw new BadRequestException(key + " exceeds maxLength");
                    }
                }
            }
        }
    }

    public ObjectNode capabilitiesFromDiscoveryItem(JsonNode item) {
        ObjectNode caps = objectMapper.createObjectNode();
        if (item.has("supportedOperations")) {
            caps.set("supportedOperations", item.get("supportedOperations"));
        } else {
            caps.putArray("supportedOperations");
        }
        if (item.has("capabilityVersion")) {
            caps.set("capabilityVersion", item.get("capabilityVersion"));
        }
        return caps;
    }

    public List<JsonNode> extractEquipmentNodes(JsonNode root) {
        List<JsonNode> items = new ArrayList<>();
        if (root == null) {
            return items;
        }
        JsonNode equipment = root.get("equipment");
        if (equipment != null && equipment.isArray()) {
            equipment.forEach(items::add);
            return items;
        }
        if (equipment != null && equipment.isObject() && !equipment.has("id") && !equipment.has("status")) {
            Iterator<Map.Entry<String, JsonNode>> fields = equipment.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                ObjectNode copy = objectMapper.createObjectNode();
                if (entry.getValue().isObject()) {
                    copy.setAll((ObjectNode) entry.getValue());
                }
                copy.put("id", entry.getKey());
                items.add(copy);
            }
            return items;
        }
        if (equipment != null && equipment.isTextual()) {
            ObjectNode copy = objectMapper.createObjectNode();
            copy.put("id", equipment.asText());
            root.fields().forEachRemaining(entry -> {
                if (!List.of("equipment", "schemaVersion", "deviceId", "plantId", "tenantId",
                        "messageId", "timestamp", "readings", "commandId", "messageType",
                        "inventoryMode", "inventoryVersion").contains(entry.getKey())) {
                    copy.set(entry.getKey(), entry.getValue());
                }
            });
            items.add(copy);
        }
        return items;
    }

    public String equipmentId(JsonNode item) {
        if (item == null) {
            return null;
        }
        if (item.hasNonNull("id")) {
            return item.get("id").asText().trim().toLowerCase(Locale.ROOT);
        }
        if (item.hasNonNull("equipment")) {
            return item.get("equipment").asText().trim().toLowerCase(Locale.ROOT);
        }
        if (item.hasNonNull("equipmentId")) {
            return item.get("equipmentId").asText().trim().toLowerCase(Locale.ROOT);
        }
        return null;
    }

    public JsonNode normalizeParameters(JsonNode item) {
        if (item == null || !item.isObject()) {
            return null;
        }
        if (item.has("parameters") && item.get("parameters").isObject()) {
            return item.get("parameters");
        }
        ObjectNode copy = objectMapper.createObjectNode();
        item.fields().forEachRemaining(entry -> {
            String key = entry.getKey();
            if (!List.of("id", "equipment", "equipmentId", "name", "type", "controlMode", "status",
                    "supportedOperations", "capabilityVersion", "faults", "interlocks",
                    "acceptedParameters", "parameters").contains(key)) {
                copy.set(key, entry.getValue());
            }
        });
        return copy.size() == 0 ? null : copy;
    }

    private void checkRange(JsonNode def, double n, String key) {
        if (def.has("min") && n < def.get("min").asDouble()) {
            throw new BadRequestException(key + " is below minimum");
        }
        if (def.has("max") && n > def.get("max").asDouble()) {
            throw new BadRequestException(key + " is above maximum");
        }
    }

    private double toDouble(Object raw, String key) {
        try {
            return raw instanceof Number number ? number.doubleValue() : Double.parseDouble(String.valueOf(raw));
        } catch (Exception ex) {
            throw new BadRequestException(key + " must be a number");
        }
    }

    private long toLong(Object raw, String key) {
        double n = toDouble(raw, key);
        if (Math.rint(n) != n) {
            throw new BadRequestException(key + " must be an integer");
        }
        return (long) n;
    }

    private String text(JsonNode root, String field) {
        return root != null && root.has(field) && !root.get(field).isNull()
                ? root.get(field).asText()
                : null;
    }
}
