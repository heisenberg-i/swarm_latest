# SWARM PLC — API Documentation

Base path: `/api/plc`  
Auth: Bearer JWT · Role: **SUPER_ADMIN**  
Content-Type: `application/json`

Successful envelope:

```json
{ "success": true, "message": "...", "data": { } }
```

## GET `/plc/equipment`

Query: `plantId` (optional).

Returns discovered equipment for enabled plants the user can access.

Response `data`: array of equipment objects including:

`id`, `plantId`, `deviceId`, `deviceUid`, `equipment`, `name`, `type`, `controlMode`, `reportedStatus` / `status`, `parameters`, `supportedOperations`, `capabilities`, `capabilityVersion`, `inventoryVersion`, `present`, `lastTelemetryAt`, `pendingStatus`, `lastCommandError`, …

## GET `/plc/equipment/{id}`

Single equipment row by database id.

## GET `/plc/commands`

Query: `plantId` and/or `deviceId`+`equipment`, optional `limit` (default 20, max 100).

## POST `/plc/commands`

Request:

```json
{
  "plantId": 7,
  "deviceId": 11,
  "equipment": "motor-01",
  "operationId": "START",
  "parameters": {},
  "expirySeconds": 30
}
```

Legacy fields still accepted: `commandId`, `status`, `payload`.

Response includes `commandId`, `messageId`, `commandState`, `published`, `publishError`, `operationId`, `reportedStatus` (unchanged by the click).

Errors: `400` unknown/unsupported operation or validation; `403` not Super Admin / PLC disabled / wrong tenant; `404` plant/device.

## GET `/plc/devices/{deviceId}/payload-examples`

Returns dedicated **PLC** protocol examples (never IoT `readings`):

- `protocol`: `"PLC"`
- `schemaVersion`: `"2.0"`
- `topics.inbound` / `topics.outboundCommand`
- `discovery`, `telemetry`, `command`, `commandResult` JSON objects

## GET `/plc/devices/{deviceId}/payload-config`

Diagnostics only (legacy schema blob if present). **Not** used to configure equipment inventory and **not** an IoT payload.

## GET `/plc/devices/{deviceId}/mqtt-messages`

Recent MQTT diagnostic rows for the device.

## Removed

- `PUT /plc/devices/{id}/payload-config` — equipment schema write removed from PLC controller.
- `POST /plc/devices/{id}/payload-preview` — removed with schema CRUD UI.
