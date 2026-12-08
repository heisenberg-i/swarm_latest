# SWARM system architecture

This document describes SWARM as implemented in this repository after PLC integration. It is not a target-state design.

NOVA Space Op remains a separate module. This work did not modify NOVA source, APIs, or workflows.

ESP32 firmware is not in this repository. ESP32 firmware behaviour is externally configured and was not modified or verified in this repository.

---

## Frontend architecture

- App: React 18 + Vite (`frontend/src/main.jsx`, `frontend/src/App.jsx`).
- HTTP client: Axios in `frontend/src/services/api.js`, base URL `VITE_API_URL` or `/api`.
- Auth: JWT in `localStorage`, `AuthContext` (`frontend/src/context/AuthContext.jsx`).
- Two shells:
  - Control Center (`CONTROL_CENTER_ADMIN`): `frontend/src/components/control-center/ControlCenterLayout.jsx`.
  - Plant app: `frontend/src/components/layout/MainLayout.jsx`.
- Routing is role-gated in `App.jsx` (`ProtectedRoute`).

Plant-app routes that matter for IoT/PLC:

| Path | Page | Roles |
|------|------|--------|
| `/sensors` | Field devices / pairing | SUPER_ADMIN, PLANT_ADMIN, OPERATOR |
| `/plant-hmi` | Simulated Plant HMI | SUPER_ADMIN, PLANT_ADMIN, OPERATOR when `plants.hmi_enabled` |
| `/main-control` | Main Control | SUPER_ADMIN |
| `/plc` | PLC management | SUPER_ADMIN, and at least one assigned plant with `plc_enabled` |
| `/settings` | System settings including MQTT keys | SUPER_ADMIN |

Real-time UI: there is no WebSocket. Dashboards, Control Center IoT status, and PLC management poll HTTP (PLC list every 8 seconds in `PlcManagement.jsx`).

---

## Backend architecture

- Spring Boot 3.2.5, Java 17, package `com.biopower`.
- Servlet context path `/api` (`backend/src/main/resources/application.yml`).
- Security: JWT filter + optional device credentials on `/iot/**` (`SecurityConfig`, `JwtAuthenticationFilter`, `DeviceAuthenticationFilter`).
- Telemetry ingest (HTTP + MQTT) converges on `TelemetryIngestService`.
- PLC reports reuse the same MQTT handler and optional HTTP `/iot/batch` fields, then `PlcIngestService`.
- PLC commands are a Super Admin REST API that publishes JSON on the **same** MQTT broker configuration (`MqttCommandPublisher`). They are not HMI simulation writes.

Important backend paths:

| Area | Path |
|------|------|
| IoT HTTP ingest | `controller/IoTController.java`, `service/IoTDataService.java` |
| MQTT subscribe | `config/MqttConfig.java` (only when `mqtt.enabled=true`) |
| MQTT parse | `mqtt/MqttTelemetryHandler.java` |
| Telemetry persist | `service/TelemetryIngestService.java` |
| Device registry | `service/DeviceProvisioningService.java` |
| HMI (simulation) | `controller/HmiController.java`, `service/HmiService.java` |
| PLC ingest | `service/PlcIngestService.java` |
| PLC commands | `controller/PlcController.java`, `service/PlcCommandService.java` |
| Main Control | `controller/MainControlController.java`, `service/MainControlService.java` |
| MQTT placeholders | `mqtt/MqttBrokerProperties.java` |

---

## Database architecture

- PostgreSQL + TimescaleDB. Flyway migrations in `backend/src/main/resources/db/migration/`.
- Tenancy: `plants.tenant_id` → `tenants` / JPA `Company`. Users have `tenant_id` and `user_plants`.
- Devices: `devices` plus sidecar `device_registry` (`Device` entity `@SecondaryTable`).
- IoT readings: `sensor_readings` (hypertable owned outside V1 in some deployments) and app `sensor_nodes`.
- PLC: `plants.plc_enabled`, `plc_equipment`, `plc_commands` (V4).

See `docs/SWARM_DATABASE_REFERENCE.md`.

---

## Authentication

- Local JWT (`jwt.secret`, `jwt.expiration`) and optional emPOWER SaaS identity (`biopower.identity.*`).
- Device MQTT/HTTP: device UID + secret (`DeviceSecretHasher`). MQTT subscriber path often cannot see publisher passwords; `mqtt.trust-broker-acls` then trusts broker ACLs (`MqttTelemetryHandler`).
- Public ingest: `POST /iot/data` and `POST /iot/batch` are `permitAll` at the filter level; `TelemetryIngestService` still applies device/legacy-compat rules.

---

## Authorization and roles

Implemented roles (`UserRole` / `ROLE_*`):

- `CONTROL_CENTER_ADMIN` — Control Center only.
- `SUPER_ADMIN` — tenant Super Admin in the plant app.
- `PLANT_ADMIN`
- `OPERATOR`

PLC management and PLC commands are **Super Admin only** (`SecurityConfig` matchers `/plc/**`, `/main-control/**` plus `@PreAuthorize`). Plant access is enforced with `PlantAccessService.assertCanAccessPlant` / `assertCanAccessDevice` using assigned plants and `principal.companyId` vs `device.tenantId`. Frontend-supplied tenant IDs are not trusted for PLC writes.

HMI live commands remain Plant Admin or Super Admin inside `HmiService` and update **simulated** `hmi_equipment_state` only (`simulationMode: true`).

---

## Tenant and plant relationships

```
Company (tenants)
  └── Plant (plants.tenant_id)
        ├── SensorNode
        ├── Device (devices.tenant_id + device_registry.plant_id)
        ├── HMI equipment (optional, Control Center hmi_enabled)
        └── PLC equipment rows (plc_equipment, Super Admin plc_enabled)
```

Control Center assigns plants to companies. Super Admin only sees assigned plants (`PlantAccessService.resolveAccessiblePlantIds`).

---

## Main Control

There was **no** pre-existing Main Control page and **no** plant-level IoT enable flag. IoT MQTT is gated by `MQTT_ENABLED` / `mqtt.enabled`.

Implemented Main Control (`/main-control`):

- Read-only IoT MQTT snapshot (enabled/configured/connected, broker URL, existing telemetry topics).
- PLC MQTT placeholder read/write patterns.
- Per-plant PLC ENABLED / DISABLED persisted as `plants.plc_enabled`.
- Turning PLC off does **not** publish a shutdown command (`MainControlService.setPlcEnabled` only updates the column).

---

## IoT architecture

See `docs/SWARM_IOT_ESP32_COMMUNICATION.md`.

ESP32 (external) → MQTT `swarm/v1/{tenant}/{plant}/{deviceUid}/telemetry` and/or HTTP `POST /api/iot/batch` → `TelemetryIngestService` → `sensor_readings` / `sensor_nodes` → plant app Field Devices (polling).

---

## PLC architecture

See `docs/SWARM_PLC_INTEGRATION.md`.

PLC uses the same ESP32 identity and MQTT client. Distinguishing PLC from sensor telemetry uses the two extra JSON fields `equipment` and `status` (no third type field). Empty `readings` plus those two fields is treated as PLC-only.

---

## Frontend/backend communication

All plant-app and Control Center calls go through `/api` REST. JWT `Authorization: Bearer`. Device ingest may use `X-SWARM-Device-Id` / `X-SWARM-Device-Secret`.

---

## Real-time update mechanism

Polling only. No STOMP/WebSocket implementation was found for plant telemetry or PLC status.
