# SWARM PLC integration

> **Updated (discovery-driven PLC):** Complete manuals and v2 payload specs live under [`docs/plc/`](./plc/README.md).  
> Equipment inventory and operations are discovered from the PLC (`DISCOVERY` / `TELEMETRY` / `COMMAND` / `COMMAND_RESULT`). SWARM no longer provides equipment schema CRUD.

Implemented in SWARM only. ESP32 firmware behaviour is externally configured and was not modified or verified in this repository.

PLC reuses the existing ESP32 identity, MQTT broker settings, and IoT JSON envelope. Protocol **2.0** uses JSON `messageType`. Legacy v1 messages that only include `equipment` + `status` remain accepted. Sensor `readings` may appear in the same JSON; both pipelines then run (`MqttTelemetryHandler.handle`).

---

## Main Control PLC toggle

- UI: `frontend/src/pages/MainControl.jsx` (Super Admin, `/main-control`).
- API: `GET /api/main-control`, `PATCH /api/main-control/plants/{plantId}/plc` with `{ "enabled": true|false }`.
- Persistence: `plants.plc_enabled` (default `false`).
- Disabling PLC hides `/plc` in the sidebar when no assigned plant remains enabled, and command APIs return 403 `PLC is disabled for this plant`.
- Disabling PLC does **not** publish OFF/stop to equipment (`MainControlService.setPlcEnabled`).

IoT MQTT ENABLED/DISABLED on this page is **read-only** and reflects `mqtt.enabled` / connection health. There was no existing plant-level IoT toggle; none was added, so existing ingest behaviour is unchanged.

---

## Access and permissions

- Super Admin only (`ROLE_SUPER_ADMIN`).
- Operator / Plant Admin: `403` on `/plc/**` and `/main-control/**`.
- Unauthenticated: `401`.
- Device must belong to an assigned plant; `device.tenantId` must match `principal.companyId` when both are set (`PlcCommandService.sendCommand`).
- Commands require a previously reported equipment row (ESP32 must have sent `equipment`/`status` first).

---

## PLC management screen

`frontend/src/pages/PlcManagement.jsx` — table of persisted `plc_equipment` rows, not a hardcoded motor/pump list.

Columns: equipment, reported status, device, plant, pending command, last updated, control button.

Control mapping from **reported** status (not a catalog of asset types):

| Reported | Button sends |
|----------|----------------|
| ON | OFF |
| OFF | ON |
| OPEN | CLOSED |
| CLOSED | OPEN |
| RUNNING | STOPPED |
| STOPPED | RUNNING |

Other status strings show “No mapped action” rather than inventing GPIO or extra fields.

Pending UI: button disabled while a command is in flight or `pendingStatus` is set. Reported ON/OFF does not change because the button was clicked.

Polling: 8 seconds (`plcAPI.listEquipment`).

---

## Incoming PLC payload

Same routing envelope as IoT v1, plus:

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

- `equipment`: 1–64 chars `[A-Za-z0-9][A-Za-z0-9._-]*`, stored lowercase (`PlcPayloadFields`).
- `status`: 1–32 chars same charset, stored uppercase.

HTTP equivalent: `POST /api/iot/batch` with `plantId`, `deviceId`, `equipment`, `status` (and optional `readings`).

MQTT topics accepted for routing:

- Existing IoT: `swarm/v1/{tenant}/{plantId}/{deviceUid}/telemetry` if `equipment`+`status` present.
- Placeholder PLC read: `swarm/v1/{tenant}/{plantId}/{deviceUid}/plc` (`MqttTelemetryHandler.SWARM_V1_PLC`).

---

## Outgoing PLC command payload

Built in `PlcCommandService.buildPayload`:

```json
{
  "schemaVersion": "1.0",
  "deviceId": "SWARM-HUB-ABCD",
  "plantId": 7,
  "tenantId": "00000000-0000-4000-8000-000000000003",
  "messageId": "plc-<uuid>",
  "timestamp": "2026-12-01T10:00:00Z",
  "equipment": "motor",
  "status": "OFF"
}
```

No GPIO field. Published QoS 1, not retained (`MqttCommandPublisher`).

---

## How payloads are received

`MqttTelemetryHandler` → `PlcIngestService.ingest` → upsert `plc_equipment` for `(device_id, equipment)` with **reported** status and timestamp. Device `last_seen_at` is updated.

If the reported status matches `pending_status`, pending is cleared and the linked `plc_commands` row becomes `ACKNOWLEDGED`.

---

## How commands are sent

1. Super Admin clicks a control button.
2. `POST /api/plc/commands` `{ plantId, deviceId, equipment, status }`.
3. AuthZ + `plc_enabled` + known equipment.
4. Insert `plc_commands` state `SUBMITTED`; set `pending_status` on equipment **without** changing `reported_status`.
5. `MqttCommandPublisher.publish(writeTopic, json)` using the existing broker URL.
6. State `PUBLISHED` or `PUBLISH_FAILED` (e.g. `MQTT_ENABLED=false`). Application does not crash on placeholder/missing broker; the API returns the publish error.
7. Displayed equipment state stays at last ESP32 report until a matching ingest arrives.

---

## MQTT read/write configuration

Same broker as IoT (`mqtt.broker-url`). IoT `mqtt.swarm-topic` is unchanged.

| Setting | Env | Default | Notes |
|---------|-----|---------|--------|
| `mqtt.plc-read-topic` | `MQTT_PLC_READ_TOPIC` | `swarm/v1/+/+/+/plc` | PLACEHOLDER — NOT A LIVE BROKER ADDRESS. Added to the same inbound subscribe list when MQTT is enabled. |
| `mqtt.plc-write-topic-template` | `MQTT_PLC_WRITE_TOPIC_TEMPLATE` | `swarm/v1/{tenantId}/{plantId}/{deviceUid}/plc/command` | PLACEHOLDER. Tokens replaced in `PlcIngestService.writeTopic`. |

The MQTT broker is not hosted as part of this change. `mqtt.enabled` still defaults to `false`. When false, commands are stored as `PUBLISH_FAILED` with message `MQTT is disabled (MQTT_ENABLED=false). Command was not published.`

Settings UI also seeds `mqtt.plc.read.topic` and `mqtt.plc.write.topic.template` in `system_settings`. Runtime subscribe/publish still uses `application.yml` / env (`MqttBrokerProperties`), same limitation as existing IoT Settings keys.

---

## Database structure

See `docs/SWARM_DATABASE_REFERENCE.md` (`plc_equipment`, `plc_commands`, `plants.plc_enabled`).

---

## API endpoints

| Method | Path | Role |
|--------|------|------|
| GET | `/api/main-control` | SUPER_ADMIN |
| PATCH | `/api/main-control/plants/{plantId}/plc` | SUPER_ADMIN |
| GET | `/api/plc/equipment?plantId=` | SUPER_ADMIN |
| POST | `/api/plc/commands` | SUPER_ADMIN |

Example command response (`ApiResponse`):

```json
{
  "success": true,
  "message": "Command stored but not published.",
  "data": {
    "commandId": 88,
    "equipment": "motor",
    "requestedStatus": "OFF",
    "reportedStatus": "ON",
    "commandState": "PUBLISH_FAILED",
    "published": false,
    "writeTopic": "swarm/v1/{tenant}/7/SWARM-HUB-ABCD/plc/command"
  }
}
```

`reportedStatus` remains `ON` until ESP32 reports `OFF`.

---

## Frontend / backend classes

- Frontend: `MainControl.jsx`, `PlcManagement.jsx`, `api.js` `mainControlAPI` / `plcAPI`, `MainLayout.jsx` nav.
- Backend: `PlcController`, `MainControlController`, `PlcCommandService`, `PlcIngestService`, `MqttCommandPublisher`, `PlcPayloadFields`.

---

## Status vs acknowledgement

| State | Meaning |
|-------|---------|
| Command submitted | `plc_commands` row exists (`SUBMITTED`) |
| Published | MQTT `publish` succeeded (`PUBLISHED`) |
| Publish failed | MQTT off or exception (`PUBLISH_FAILED`); `last_command_error` set |
| ESP32 acknowledgement | Reported `status` matches pending, or inbound `messageId` matches command (`ACKNOWLEDGED`) |
| Displayed ON/OFF | `plc_equipment.reported_status` from ingest only |
