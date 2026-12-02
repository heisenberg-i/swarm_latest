# SWARM IoT / ESP32 communication

ESP32 firmware behaviour is externally configured and was not modified or verified in this repository.

EC engineers configure the hub on the device LAN. SWARM’s Connect Device / ESP proxy helpers talk to RFC1918 addresses from the **browser or a co-located backend**; they do not implement GPIO maps. GPIO assignment is not a SWARM UI (`Devices.jsx` / `FieldDeviceDetail.jsx` state this explicitly).

---

## How ESP32 communicates with SWARM (confirmed in this repo)

Two ingest adapters share `TelemetryIngestService`:

1. HTTP `POST /api/iot/data` and `POST /api/iot/batch` (`IoTController`, `IoTDataService`).
2. MQTT subscribe (`MqttConfig` when `mqtt.enabled=true`) → `MqttTelemetryHandler.handle`.

Devices are registered in Control Center (`DeviceProvisioningService`). Provisioning export field `mqttTelemetryTopic` is:

```text
swarm/v1/{tenantId}/{plantId}/{deviceUid}/telemetry
```

Source: `DeviceProvisioningService.toProvisioning`.

---

## Actual incoming payload format (IoT v1)

From `MqttTelemetryHandler.ingestV1` and hardware docs aligned with code:

```json
{
  "schemaVersion": "1.0",
  "deviceId": "SWARM-HUB-ABCD",
  "messageId": "m-100",
  "timestamp": "2026-11-07T10:30:00Z",
  "readings": [
    { "channelId": 1, "value": 38.5 },
    { "channelId": 2, "value": 7.2 }
  ]
}
```

Required for v1: non-empty `readings` with numeric `value` and `channelId` or `nodeId` (or `sensorType`). Optional envelope fields handled when present: `chipId`, `firmwareVersion`, `rssi`, `ip`, `plantId`.

Legacy MQTT (no `readings` array): `plantId`, `nodeId`, `sensorType`, `value` (`ingestLegacy`).

HTTP batch (`IoTBatchRequest`) historically required `plantId` + `readings[]` with `nodeId`, `sensorType`, `value`. After PLC work, `readings` may be omitted **only if** `equipment` and `status` are both present; a payload with neither is rejected (`IoTDataService.ingestBatch`).

---

## Incoming processing flow

1. Authenticate device (headers, MQTT username/password, or trust-broker-ACLs + registry).
2. Topic `swarm/v1/{tenant}/{plantId}/{deviceUid}/telemetry` must match registered plant/device/tenant UUID when the tenant segment is a UUID (`MqttTelemetryHandler.validateTopicMatchesDevice`).
3. Payload `deviceId` / `plantId` must agree with topic and principal.
4. `TelemetryIngestService.ingest` maps channels, writes `sensor_readings`, updates `sensor_nodes` last seen, records `sensor_messages` by `messageId` (duplicates ignored).
5. Rejected messages can be stored in `ingest_rejected`.

---

## Outgoing payload format (existing Main Control / HMI)

Plant HMI “commands” (`POST /api/hmi/{plantId}/commands`) update **server-side simulated state** (`HmiService.applyCommand`, `simulationMode: true`). They do **not** publish MQTT and do **not** contain GPIO. That is confirmed in `HmiService.getDiagram` / `getState`.

There was **no** MQTT outbound publisher for IoT sensor commands before PLC work. IoT is ingest-only on MQTT (`MqttConfig` inbound adapter only).

PLC writes added `MqttCommandPublisher`, using the same `mqtt.broker-url` / `MqttPahoClientFactory` when MQTT is enabled. See `docs/SWARM_PLC_INTEGRATION.md`.

Local ESP configure (not cloud command to motors):

- `EspProxyService.configure` → `POST http://{lan-ip}/swarm/configure` with JSON body (may include `swarmUrl`).
- Frontend `deviceAPI.espConfigure` / `espClient.js` for LAN.

---

## API endpoints (IoT)

| Method | Path | Auth |
|--------|------|------|
| POST | `/api/iot/data` | permitAll + device/legacy rules |
| POST | `/api/iot/batch` | permitAll + device/legacy rules |
| GET | `/api/control-center/iot/status` | CONTROL_CENTER_ADMIN |
| GET | `/api/health` | public; includes `mqtt.*` |
| POST | `/api/devices/pair` | authenticated plant user |
| GET/POST | `/api/devices/esp/*` | authenticated; LAN proxy |

---

## MQTT broker configuration

From `application.yml` (runtime, not the Settings table):

| Key | Env | Default |
|-----|-----|---------|
| `mqtt.enabled` | `MQTT_ENABLED` | `false` |
| `mqtt.broker-url` | `MQTT_BROKER` | `tcp://localhost:1883` |
| `mqtt.client-id` | `MQTT_CLIENT_ID` | `swarm-backend` |
| `mqtt.topic` (legacy subscribe) | `MQTT_LEGACY_TOPIC` | `biopower/sensors/#` |
| `mqtt.swarm-topic` (IoT read) | `MQTT_SWARM_TOPIC` | `swarm/v1/+/+/+/telemetry` |
| `mqtt.username` / `password` | `MQTT_USER` / `MQTT_PASSWORD` | empty |
| `mqtt.trust-broker-acls` | `MQTT_TRUST_BROKER_ACLS` | `true` |

`system_settings` keys `mqtt.broker.url` and `mqtt.topic` exist for the Super Admin Settings UI (`SettingsService.initializeDefaults`). **MqttConfig does not read those rows.** Changing Settings in the UI does not by itself retarget the Spring MQTT client.

Public host exported to hardware: `biopower.swarm.mqtt-public-host` / `mqtt-public-port` (`SWARM_MQTT_PUBLIC_HOST` default `127.0.0.1`, port `1884`).

---

## Read address / topic (IoT)

- Subscribe pattern: `swarm/v1/+/+/+/telemetry` (`mqtt.swarm-topic`).
- Per-device publish topic: `swarm/v1/{tenantId}/{plantId}/{deviceUid}/telemetry`.
- Legacy: `biopower/sensors/#`.

IoT has no separate write topic in the pre-PLC code.

---

## Acknowledgement and feedback

- HTTP ingest returns `ApiResponse` with created readings.
- MQTT ingest is fire-and-forget from the device’s perspective; SWARM dedupes `messageId`.
- Control Center IoT status: `messagesReceived`, `failures`, `lastError`, recent `ingest_rejected`.
- HMI command “ack” is simulated state, not ESP32 ack.

---

## Database storage

Sensor nodes, readings, device registry, ingest rejections, sensor_messages. See `docs/SWARM_DATABASE_REFERENCE.md`.

---

## Frontend update flow

Field Devices (`Sensors.jsx`) loads `/sensor-nodes` and `/field-devices`. Dashboard loads `/dashboard/{plantId}`. No push channel.
