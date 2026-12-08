# SWARM environment and configuration

Secrets, passwords, tokens, and private credentials are not listed with real values. Use `.env` locally; examples are in `.env.example` and `backend/.env.example`.

---

## Backend (`application.yml`)

Read by Spring Boot. Profile overlays: `application-dev.yml`, `application-prod.yml`, `application-standby.yml`.

### Database

| Name | Purpose | Where read | Required | Placeholder |
|------|---------|------------|----------|-------------|
| `SPRING_DATASOURCE_*` / `spring.datasource.*` | JDBC URL, user, password | Spring DataSource | Yes in real deploy | No |
| `DB_SSL_MODE` | Compose SSL mode | docker-compose | Optional | No |

Exact production JDBC URL: **NOT VERIFIED — requires confirmation** (do not copy from `.env`).

### JWT / auth

| Name | Purpose | Where read | Required | Placeholder |
|------|---------|------------|----------|-------------|
| `JWT_SECRET` | HMAC secret | `jwt.secret` | Yes (no default in main yml) | No |
| `JWT_EXPIRATION` | Token TTL ms | `jwt.expiration` | No (default 86400000) | No |
| `IDENTITY_MODE` | `local` or SaaS | `biopower.identity.mode` | No | No |
| `SAAS_ACCOUNTS_URL`, `SAAS_CLIENT_ID`, `SAAS_CLIENT_SECRET`, `SAAS_APP_URL` | emPOWER SSO | `biopower.identity.saas.*` | If SaaS | No |

### MQTT / IoT (existing — unchanged defaults)

| Name | Purpose | Where read | Required | Placeholder |
|------|---------|------------|----------|-------------|
| `MQTT_ENABLED` | Create inbound MQTT client | `mqtt.enabled` (`MqttConfig` `@ConditionalOnProperty`) | No, default `false` | No |
| `MQTT_BROKER` | Broker URI | `mqtt.broker-url` | If MQTT on; default `tcp://localhost:1883` | Often local-only, not a hosted production broker |
| `MQTT_CLIENT_ID` | Client id | `mqtt.client-id` | No | No |
| `MQTT_SWARM_TOPIC` | **IoT read** subscribe | `mqtt.swarm-topic` | No | Default `swarm/v1/+/+/+/telemetry` |
| `MQTT_LEGACY_TOPIC` | Legacy subscribe | `mqtt.topic` | No | `biopower/sensors/#` |
| `MQTT_USER` / `MQTT_PASSWORD` | Broker login for SWARM subscriber | `mqtt.username` / `password` | If broker requires auth | Do not commit real passwords |
| `MQTT_TRUST_BROKER_ACLS` | Trust publisher identity via ACL | `mqtt.trust-broker-acls` | No, default true | No |
| `SWARM_MQTT_PUBLIC_HOST` / `PORT` | Host:port written into provisioning export | `biopower.swarm.mqtt-public-*` | No | Defaults `127.0.0.1:1884` |
| `SWARM_IOT_COMPAT_LEGACY` | Allow unauthenticated legacy ingest | `biopower.iot.compat-legacy` | No | default `true` in main yml, `false` in prod yml |
| `SWARM_IOT_MAX_READINGS` | Cap readings per message | `biopower.iot.max-payload-readings` | No | 64 |

IoT write address: **not configured** — IoT MQTT is subscribe-only.

### MQTT / PLC (added)

| Name | Purpose | Where read | Required | Placeholder |
|------|---------|------------|----------|-------------|
| `MQTT_PLC_READ_TOPIC` | Extra subscribe pattern on the **same** inbound adapter | `mqtt.plc-read-topic`, `MqttConfig.inbound`, `MqttBrokerProperties` | No | **PLACEHOLDER — NOT A LIVE BROKER ADDRESS.** Default `swarm/v1/+/+/+/plc` |
| `MQTT_PLC_WRITE_TOPIC_TEMPLATE` | Publish template for commands | `mqtt.plc-write-topic-template`, `PlcCommandService` | No | **PLACEHOLDER — NOT A LIVE BROKER ADDRESS.** Default `swarm/v1/{tenantId}/{plantId}/{deviceUid}/plc/command` |

How to replace later: set env to the hosted broker’s real topic strings; keep `MQTT_SWARM_TOPIC` as-is unless IoT firmware changes. Same `MQTT_BROKER` / `MQTT_ENABLED`.

Missing/placeholder broker: `MqttCommandPublisher` catches publish failures and returns `PUBLISH_FAILED`; it does not abort the process. With `MQTT_ENABLED=false` the inbound client beans are not created (`MqttConfig`).

### Other backend

| Name | Purpose | Where read | Required | Placeholder |
|------|---------|------------|----------|-------------|
| `PORT` / `SERVER_PORT` | HTTP port | server.port | No | 8080 compose / 8081 dev |
| `CORS_ORIGINS` | Browser origins | `biopower.cors.allowed-origins` | No | listed localhost + swarm hosts |
| `SWARM_BOOTSTRAP_ADMIN_EMAIL` / `PASSWORD` | First Control Center admin | `biopower.bootstrap.*` | Optional | No |
| `NOVA_LLM_API_KEY` etc. | NOVA — unchanged | `biopower.nova-space-op.*` | Optional | No |

---

## Frontend

| Name | Purpose | Where read | Required | Placeholder |
|------|---------|------------|----------|-------------|
| `VITE_API_URL` | API base | `frontend/src/services/api.js` `resolveApiBase` | No | If empty: `/api`, native prod `https://api.swarm.co.in/api` |

No PLC-specific frontend env vars.

---

## Docker Compose

`docker-compose.yml` passes `MQTT_ENABLED`, `MQTT_BROKER`, `MQTT_SWARM_TOPIC`, and the new `MQTT_PLC_READ_TOPIC` / `MQTT_PLC_WRITE_TOPIC_TEMPLATE` into `swarm-backend`. Mosquitto service `swarm-mqtt` is optional infrastructure; this PLC work does not claim it is live.

---

## Authentication-related (plant app)

Login: `POST /api/auth/login`. Tokens in browser `localStorage`. PLC APIs require Super Admin JWT. Device ingest secrets are one-time provisioning fields — never shown in PLC UI.

---

## Deployment notes

- `mqtt.enabled=false` is the compiled default; PLC commands will not reach a broker until MQTT is enabled and a broker exists.
- Settings page MQTT rows are not the Spring `@Value` source of truth.
- Do not point `MQTT_BROKER` at an invented public hostname; keep a non-production URI until the real broker is hosted.
