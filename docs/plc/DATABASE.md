# SWARM PLC — Database Documentation

## Migrations

| Migration | Purpose |
|-----------|---------|
| `V4__plc_integration.sql` | `plants.plc_enabled`, `plc_equipment`, `plc_commands` |
| `V5__plc_schema_align.sql` | Additive alignment |
| `V6__device_payload_config.sql` | `parameters`, `config_version`, `device_payload_configs`, `mqtt_messages` |
| `V8__plc_discovery_driven.sql` | Discovery fields + command lifecycle columns |

All additive; no history deletion.

## `plc_equipment`

| Column | Type | Notes |
|--------|------|-------|
| id | BIGINT PK | |
| tenant_id, plant_id, device_id | FK identity | |
| equipment | VARCHAR(64) | Unique with device_id |
| name, equipment_type | VARCHAR | From DISCOVERY |
| control_mode | VARCHAR(32) | From TELEMETRY / result |
| reported_status | VARCHAR(32) | Actual status |
| parameters | JSONB | Live parameters |
| capabilities | JSONB | Includes `supportedOperations` |
| capability_version, inventory_version | INT | |
| present | BOOLEAN | Soft presence |
| retired_at | TIMESTAMP | Set when FULL inventory drops item |
| last_telemetry_at, last_discovery_at | TIMESTAMP | |
| accepted_parameters | JSONB | PLC-confirmed AUTO params |
| pending_* | | In-flight command tracking |
| Unique | (device_id, equipment) | |

## `plc_commands`

| Column | Type | Notes |
|--------|------|-------|
| message_id | VARCHAR unique | Correlation id |
| operation_id | VARCHAR | Advertised operation |
| parameters | JSONB | |
| command_state | VARCHAR | Lifecycle enum |
| expires_at, accepted_at, executed_at, timed_out_at | TIMESTAMP | |
| result_payload | JSONB | Raw COMMAND_RESULT |
| error_code, error_message | | |
| requested_by | FK users | Authenticated operator |
| requested_status | VARCHAR | Legacy/compat field (NOT NULL) |

## Retention

Rows are not physically deleted when equipment disappears from inventory. `present=false` + `retired_at` mark absence.
