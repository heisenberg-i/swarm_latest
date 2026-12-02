# SWARM database reference (IoT and PLC)

Schema as defined in Flyway and JPA in this repository. Hypertable ownership of `sensor_readings` / `devices` / `tenants` is documented in `V1__swarm_app_schema.sql` as existing objects not created by that file.

Live `information_schema` dump: **NOT VERIFIED — requires confirmation** (PostgreSQL was not reachable on `localhost:5432` during this work).

---

## Tenant and plant ownership

### `tenants`

Referenced by FK; not created in V1 (existing identity table). JPA entity `Company`.

### `plants` — `V1__swarm_app_schema.sql` + `V4__plc_integration.sql`

| Column | Type | Notes |
|--------|------|--------|
| plant_id | BIGINT PK identity | |
| plant_name | VARCHAR(255) NOT NULL | |
| plant_type | VARCHAR(32) NOT NULL | |
| location | VARCHAR(500) | |
| capacity | DOUBLE PRECISION | |
| feedstock_type | VARCHAR(255) | |
| installation_date | DATE | |
| status | VARCHAR(32) NOT NULL DEFAULT ACTIVE | |
| enabled_sensor_types | VARCHAR(1000) | |
| hmi_enabled | BOOLEAN NOT NULL DEFAULT FALSE | Control Center HMI toggle |
| plc_enabled | BOOLEAN NOT NULL DEFAULT FALSE | Super Admin PLC toggle (V4) |
| tenant_id | UUID FK → tenants | |
| created_at / updated_at | TIMESTAMP | |

Index: `idx_plants_tenant (tenant_id)`.

### `users`, `user_plants`

User `tenant_id` FK to `tenants`. `user_plants` PK `(user_id, plant_id)`.

---

## IoT / device records

### `devices`

Not created in V1 (existing). JPA `Device`: `id`, `tenant_id`, `device_id` (UID), `metadata` jsonb, `removed_at`.

### `device_registry` — V1 sidecar PK `device_pk` → `devices(id)`

`plant_id`, `chip_id`, `device_name`, `device_kind`, `lifecycle`, `secret_hash`, `legacy_compat`, `last_seen_at`, `last_ip`, `last_rssi`, `firmware_version`, `config_version`.

### `sensor_nodes` — V1

`node_id`, `plant_id` FK, `node_name`, `sensor_type`, `device_chip_id`, `device_ip`, `firmware_version`, battery/signal, `status`, `last_reading_at`.

### `device_channels` — V1

`device_id` → `devices`, `channel_id`, `sensor_node_id`, measurement mapping, unique `(device_id, channel_id)`.

### `ingest_rejected` — V1

Ingest failures: `device_uid`, `plant_id`, `transport`, `reason_code`, `reason_detail`, `payload_excerpt`, `received_at`.

### `device_audit_events` — `V3__device_audit_events.sql`

Lifecycle audit; secrets must not be stored.

### `sensor_readings` / `sensor_messages`

Used by `TelemetryIngestService`. Table DDL for readings is **outside V1** (comment: swarm_pi is not owner). Columns used in JPA/SQL include plant_id, node_id, value JSON, raw_value, recorded_at, quality, tenant_id, device_uid, channel_id, message_id.

Exact live hypertable definition: **NOT VERIFIED — requires confirmation**.

---

## PLC records — `V4__plc_integration.sql`

### `plc_equipment`

| Column | Type | Notes |
|--------|------|--------|
| id | BIGINT PK | |
| tenant_id | UUID NOT NULL FK tenants | |
| plant_id | BIGINT NOT NULL FK plants | |
| device_id | BIGINT NOT NULL FK devices | |
| equipment | VARCHAR(64) NOT NULL | normalized lowercase name |
| reported_status | VARCHAR(32) | last ESP32 status |
| reported_at | TIMESTAMP | |
| pending_status | VARCHAR(32) | requested, not displayed as truth |
| pending_command_id | BIGINT FK plc_commands | |
| pending_since | TIMESTAMP | |
| last_command_error | VARCHAR(512) | |
| last_topic | VARCHAR(255) | MQTT topic of last report |
| created_at / updated_at | TIMESTAMP | |

Unique: `(device_id, equipment)`. Indexes: plant, tenant, device.

### `plc_commands`

| Column | Type | Notes |
|--------|------|--------|
| id | BIGINT PK | |
| tenant_id | UUID NOT NULL FK tenants | |
| plant_id | BIGINT NOT NULL FK plants | |
| device_id | BIGINT NOT NULL FK devices | |
| equipment | VARCHAR(64) NOT NULL | |
| requested_status | VARCHAR(32) NOT NULL | |
| command_state | VARCHAR(32) NOT NULL | SUBMITTED, PUBLISHED, PUBLISH_FAILED, ACKNOWLEDGED |
| message_id | VARCHAR(128) NOT NULL UNIQUE | |
| write_topic | VARCHAR(255) | |
| payload_excerpt | VARCHAR(1024) | |
| publish_error | VARCHAR(512) | |
| requested_by | BIGINT FK users | |
| published_at / acknowledged_at / created_at | TIMESTAMP | |

---

## Configuration records

### `system_settings` — V1

`setting_key` unique, `setting_value`, `category`, `description`. MQTT keys include `mqtt.broker.url`, `mqtt.topic`, and after init `mqtt.plc.read.topic`, `mqtt.plc.write.topic.template`. These are UI-editable; Spring MQTT client binds env/`application.yml`.

---

## HMI (not PLC)

`hmi_equipment`, related state tables in V1 remainder — simulated PFD, separate from `plc_equipment`.

---

## Migration files

| File | Purpose |
|------|---------|
| `V1__swarm_app_schema.sql` | App schema |
| `V2__seed_app_and_h2_data.sql` | Seeds including MQTT setting rows |
| `V3__device_audit_events.sql` | Device audit |
| `V4__plc_integration.sql` | `plc_enabled`, `plc_equipment`, `plc_commands` |

Flyway apply on a live database: **NOT VERIFIED — requires confirmation** (no PostgreSQL listener during verification).
