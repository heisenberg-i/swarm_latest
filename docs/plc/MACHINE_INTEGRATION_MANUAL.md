# SWARM PLC — Machine / Equipment Integration Manual

**Audience:** PLC programmers and automation engineers  
**Protocol:** JSON over MQTT · `schemaVersion` **"2.0"** (legacy **"1.0"** still accepted)

## 0. Separation from IoT

SWARM IoT uses a **`readings[]`** telemetry JSON contract.  
SWARM PLC uses **`messageType`**: `DISCOVERY` | `TELEMETRY` | `COMMAND` | `COMMAND_RESULT` with an **`equipment`** array/object — **not** `readings`.

Do not send IoT readings payloads on the PLC protocol path and expect PLC inventory behaviour. Exclusive PLC `messageType` values are not processed by the IoT readings pipeline.

## 0. Separation from IoT

SWARM IoT uses a **`readings[]`** telemetry JSON contract.  
SWARM PLC uses **`messageType`**: `DISCOVERY` | `TELEMETRY` | `COMMAND` | `COMMAND_RESULT` with an **`equipment`** array/object — **not** `readings`.

Do not send IoT readings payloads on the PLC protocol path and expect PLC inventory behaviour. Exclusive PLC `messageType` values are not processed by the IoT readings pipeline.

## 0. Separation from IoT

SWARM IoT uses a **`readings[]`** telemetry JSON contract.  
SWARM PLC uses **`messageType`**: `DISCOVERY` | `TELEMETRY` | `COMMAND` | `COMMAND_RESULT` with an **`equipment`** array/object — **not** `readings`.

Do not send IoT readings payloads on the PLC protocol path and expect PLC inventory behaviour. Exclusive PLC `messageType` values are not processed by the IoT readings pipeline.

## 1. Architecture

```
PLC / ESP gateway  --MQTT QoS1-->  Mosquitto
                                      |
                                SWARM backend
                          PlcIngestService / PlcCommandService
                                      |
                                   PostgreSQL
                                      |
                                 SWARM /plc UI
```

- Hardware talks to the **broker only**.
- SWARM never bypasses PLC safety/interlocks.
- MQTT PUBACK ≠ physical execution.

## 2. Topics (reuse existing SWARM conventions)

| Direction | Default pattern |
|-----------|-----------------|
| PLC → SWARM | `swarm/v1/{tenantId}/{plantId}/{deviceUid}/plc` **or** same device `.../telemetry` when PLC fields/`messageType` present |
| Also accepted | `swarm/v1/devices/{deviceUid}/plc` (hardware topic family) |
| SWARM → PLC | `swarm/v1/{tenantId}/{plantId}/{deviceUid}/plc/command` |

Use exact `tenantId`, `plantId`, and `deviceUid` from Control Center provisioning export.  
Commands: QoS **1**, **not retained**.

Authenticate with the provisioned device MQTT credentials.

## 3. Message types (v2)

Set `schemaVersion` to `"2.0"` and `messageType` to one of:

- `DISCOVERY`
- `TELEMETRY`
- `COMMAND` (SWARM → PLC)
- `COMMAND_RESULT`

### 3.1 DISCOVERY (PLC → SWARM)

Authoritative inventory and capabilities.

```json
{
  "schemaVersion": "2.0",
  "messageType": "DISCOVERY",
  "deviceId": "SWARM-HUB-001",
  "plantId": 7,
  "messageId": "discovery-001",
  "timestamp": "2026-12-08T10:30:00Z",
  "inventoryMode": "FULL",
  "inventoryVersion": 3,
  "equipment": [
    {
      "id": "pump-01",
      "name": "Water Pump",
      "type": "pump",
      "capabilityVersion": 1,
      "supportedOperations": [
        {
          "id": "SET_MODE",
          "label": "Change Mode",
          "description": "Change automatic/manual operation",
          "parameters": [
            {
              "key": "controlMode",
              "label": "Control Mode",
              "type": "enum",
              "required": true,
              "values": ["AUTO", "MANUAL"]
            }
          ]
        },
        {
          "id": "SET_THRESHOLDS",
          "label": "Set Thresholds",
          "parameters": [
            {
              "key": "startLevel",
              "type": "number",
              "unit": "%",
              "required": true,
              "min": 0,
              "max": 100
            },
            {
              "key": "stopLevel",
              "type": "number",
              "unit": "%",
              "required": true,
              "min": 0,
              "max": 100
            }
          ]
        }
      ]
    }
  ]
}
```

| Field | Required | Rules |
|-------|----------|-------|
| equipment[].id | Yes | 1–64 chars `[A-Za-z0-9][A-Za-z0-9._-]*`, stored lowercase |
| inventoryMode | Recommended | `FULL` or `PARTIAL` (default treated as FULL if omitted) |
| inventoryVersion | Recommended | Integer; stale lower versions ignored |
| supportedOperations | Recommended | Array; drives UI + server validation |

**FULL** snapshot with a newer `inventoryVersion`: equipment on that device missing from the array is marked **not present** (history retained).  
**PARTIAL**: never retire missing equipment.

### 3.2 TELEMETRY (PLC → SWARM)

```json
{
  "schemaVersion": "2.0",
  "messageType": "TELEMETRY",
  "deviceId": "SWARM-HUB-001",
  "plantId": 7,
  "messageId": "telemetry-10001",
  "timestamp": "2026-12-08T10:30:00Z",
  "equipment": [
    {
      "id": "pump-01",
      "controlMode": "AUTO",
      "status": "RUNNING",
      "parameters": {
        "pressure": { "value": 2.5, "unit": "bar", "dataType": "number" },
        "tankLevel": { "value": 82, "unit": "%", "dataType": "number" }
      },
      "acceptedParameters": { "startLevel": 30, "stopLevel": 90 }
    }
  ]
}
```

- Not every equipment item must appear in every message.
- Missing `status` is stored as `UNKNOWN` (not invented RUNNING/OFF).
- Flat fields (without nested `parameters`) are also accepted for compatibility.

### 3.3 COMMAND (SWARM → PLC)

```json
{
  "schemaVersion": "2.0",
  "messageType": "COMMAND",
  "deviceId": "SWARM-HUB-001",
  "plantId": 7,
  "messageId": "cmd-20001",
  "timestamp": "2026-12-08T10:35:00Z",
  "expiresAt": "2026-12-08T10:35:30Z",
  "equipmentId": "motor-01",
  "equipment": "motor-01",
  "commandId": "START",
  "status": "START",
  "operation": {
    "id": "START",
    "parameters": {}
  }
}
```

Legacy-compatible fields (`equipment`, `commandId`, `status`) are included alongside v2 `operation`.

### 3.4 COMMAND_RESULT (PLC → SWARM)

```json
{
  "schemaVersion": "2.0",
  "messageType": "COMMAND_RESULT",
  "deviceId": "SWARM-HUB-001",
  "plantId": 7,
  "messageId": "result-30001",
  "inReplyTo": "cmd-20001",
  "timestamp": "2026-12-08T10:35:02Z",
  "equipmentId": "motor-01",
  "operationId": "START",
  "result": "EXECUTED",
  "actualState": {
    "controlMode": "MANUAL",
    "status": "RUNNING"
  },
  "error": null
}
```

Rejected example:

```json
{
  "schemaVersion": "2.0",
  "messageType": "COMMAND_RESULT",
  "inReplyTo": "cmd-20001",
  "equipmentId": "motor-01",
  "result": "REJECTED",
  "error": {
    "code": "INTERLOCK_ACTIVE",
    "message": "E-stop latched"
  }
}
```

`result` ∈ `ACCEPTED` | `REJECTED` | `EXECUTED` | `FAILED`.  
Correlate with `inReplyTo` = original command `messageId`.

## 4. Parameter types

`string`, `number`, `integer`, `boolean`, `enum` (+ optional `values`, `min`, `max`, `maxLength`, `required`, `unit`, `label`).

## 5. Legacy v1 compatibility

Still accepted:

```json
{
  "schemaVersion": "1.0",
  "deviceId": "SWARM-HUB-ABCD",
  "plantId": 7,
  "messageId": "plc-1",
  "timestamp": "2026-12-01T10:00:00Z",
  "equipment": "motor",
  "status": "ON"
}
```

Ack path: when reported `status` matches pending command status (or matching `messageId`), command becomes `EXECUTED`. Prefer explicit COMMAND_RESULT for new firmware.

## 6. Safety

The PLC must enforce interlocks, E-stop, and mode rules locally. SWARM validates advertised operations and parameters but **must not** be treated as a safety PLC.

## 7. Commissioning checklist

1. Register PLC device in Control Center; export topics/credentials.  
2. Enable plant PLC in Main Control.  
3. Publish DISCOVERY FULL.  
4. Confirm equipment on `/plc`.  
5. Publish TELEMETRY.  
6. Submit an advertised operation from UI.  
7. Return COMMAND_RESULT with `inReplyTo`.  
8. Confirm UI lifecycle and state update.

## 8. Invalid examples (rejected)

- DISCOVERY with empty `equipment` array  
- COMMAND_RESULT without `inReplyTo`  
- Operation not in `supportedOperations` when capabilities are non-empty  
- Parameter below `min` / above `max`  
- Cross-tenant or wrong `deviceId` vs authenticated device
