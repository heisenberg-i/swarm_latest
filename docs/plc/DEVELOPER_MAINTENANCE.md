# SWARM PLC — Developer / Maintenance Manual

## Local setup

1. Start stack per root `docker-compose.yml` (Postgres, Mosquitto, etc.).
2. Backend: Java 17, from `backend/` run Maven (`mvn spring-boot:run` or project scripts).
3. Frontend: `cd frontend && npm install && npm run dev`.
4. Apply Flyway migrations on startup (includes `V8__plc_discovery_driven.sql`).

## Important environment variables

| Variable | Purpose |
|----------|---------|
| `MQTT_ENABLED` | Must be `true` to publish commands |
| `MQTT_BROKER` | Broker URL |
| `MQTT_PLC_READ_TOPIC` | Default `swarm/v1/+/+/+/plc` |
| `MQTT_PLC_WRITE_TOPIC_TEMPLATE` | Default `swarm/v1/{tenantId}/{plantId}/{deviceUid}/plc/command` |

Never commit real broker passwords or device secrets.

## Debugging

- UI empty: plant `plc_enabled`, Super Admin role, DISCOVERY received.
- Publish failed: check `MQTT_ENABLED` and `plc_commands.publish_error`.
- MQTT log: `mqtt_messages` / GET `/api/plc/devices/{id}/mqtt-messages`.
- Backend logs: `PlcIngestService` / `PlcCommandService` info lines.

## Rollback

- Code: revert PLC commits / restore previous release artifact.
- DB: V8 is additive; leaving new columns unused is safe. Do not DROP without backup and approval.

## Maintenance

- Monitor `plc_commands` for TIMED_OUT / PUBLISH_FAILED rates.
- Ensure firmware `inventoryVersion` increases monotonically on FULL snapshots.
