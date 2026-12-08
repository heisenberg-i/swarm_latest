# SWARM PLC — Technical Architecture

## 1. Module boundaries

PLC-only changes touch:

- `frontend/src/pages/PlcManagement.jsx`, `frontend/src/components/plc/**`, `frontend/src/utils/plcEquipment.js`
- `frontend/src/services/api.js` (`plcAPI` section)
- Control Center `DeviceDetail.jsx` (replace schema CRUD with discovery notice)
- `backend/.../plc/**`, `Plc*Service`, `PlcController`, entities, V8 migration
- Minimal branch in shared `MqttTelemetryHandler` for `messageType` DISCOVERY/TELEMETRY/COMMAND_RESULT

IoT readings ingest, HMI simulation, and auth frameworks are unchanged in behaviour.

## 2. Frontend

```mermaid
flowchart LR
  PM[PlcManagement] --> API[plcAPI]
  PM --> Stats[PlcDashboardStats]
  PM --> Card[PlcEquipmentCard]
  PM --> Detail[PlcEquipmentDetail]
  Detail --> Form[PlcOperationForm]
  API --> BE["/api/plc"]
```

- No equipment CRUD.
- Operations and parameter forms generated from `supportedOperations` returned by the API (originating from DISCOVERY).
- Poll list every 8s; command history on demand.

## 3. Backend

```mermaid
sequenceDiagram
  participant PLC
  participant MQTT
  participant MTH as MqttTelemetryHandler
  participant PIS as PlcIngestService
  participant DB
  participant PCS as PlcCommandService
  participant UI

  PLC->>MQTT: DISCOVERY / TELEMETRY / COMMAND_RESULT
  MQTT->>MTH: message
  MTH->>PIS: ingestPayload
  PIS->>DB: upsert equipment / update command
  UI->>PCS: POST /plc/commands
  PCS->>DB: validate capabilities, insert command
  PCS->>MQTT: COMMAND
  MQTT->>PLC: command
```

Key classes:

| Class | Role |
|-------|------|
| `PlcProtocolService` | Validate discovery/telemetry/result; operation parameter rules |
| `PlcIngestService` | Persist discovery, telemetry, command results |
| `PlcCommandService` | List/detail/commands; publish COMMAND; expiry |
| `PlcController` | HTTP surface |
| `MqttCommandPublisher` | QoS1 non-retained publish |

## 4. Command lifecycle

`SUBMITTED → PUBLISHED → ACCEPTED → EXECUTED`  
Terminals: `PUBLISH_FAILED`, `REJECTED`, `FAILED`, `TIMED_OUT`  
Legacy: status-match ack → `EXECUTED` (enum also retains `ACKNOWLEDGED` for compatibility).

## 5. Discovery lifecycle

1. Upsert each equipment id with name/type/capabilities.  
2. FULL + newer inventoryVersion → mark absent ids on **same device** as `present=false`.  
3. Stale lower inventoryVersion ignored.  
4. TELEMETRY updates state without requiring prior DISCOVERY (creates row with UNKNOWN mode if needed); commands require a known row.

## 6. Security

- `/api/plc/**` → `ROLE_SUPER_ADMIN` + plant app user (not Control Center admin).
- Plant `plc_enabled` gate on commands/list.
- Tenant/plant/device checks on commands.
- Operator id from `UserPrincipal` only (`requested_by`).
- Capabilities validated server-side from DB, never from the client payload.

## 7. Performance notes

- Equipment list is plant-scoped; UI paginates client-side (24/page).
- Command expiry currently scans pending commands (acceptable for modest volumes; can be indexed query later).
