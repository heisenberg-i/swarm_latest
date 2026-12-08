# SWARM PLC — Testing and Acceptance

## Automated tests run

| Suite | Command | Result |
|-------|---------|--------|
| Frontend production build | `npm run build` (frontend) | **PASSED** (incl. PLC payload panel) |
| `plcPayloadExamples.test.js` | `node src/utils/plcPayloadExamples.test.js` | **PASSED** — no `readings` in PLC examples |
| `PlcIngestServiceTest` | Maven | **PASSED** (after lenient stubbing fix) |
| `PlcCommandServiceTest` | Maven | **PASSED** |
| `PlcProtocolServiceTest` | Maven | **PASSED** |
| `PlcSchemaServiceTest` | Maven | **PASSED** |
| `PlcPayloadFieldsTest` | Maven | **PASSED** |
| `MqttTelemetryHandlerTest` | Maven | **PASSED** (IoT regression) |
| `MqttIngestRetryTest` | Maven | **PASSED** |

Full Spring Boot integration against a live broker/DB was **not** executed in this environment (no compose stack brought up for E2E). Unit coverage exercises discovery, telemetry ack→EXECUTED, COMMAND_RESULT correlation, unsupported operations, and publish-failed non-optimistic status.

## Manual / acceptance scenarios

| # | Scenario | Expected | Status |
|---|----------|----------|--------|
| 1 | DISCOVERY FULL creates equipment | Rows on `/plc` | Implemented; unit-tested |
| 2 | TELEMETRY updates mode/status/params | Card updates | Implemented; unit-tested legacy path |
| 3 | Dynamic operations from discovery | Form from `supportedOperations` | Implemented FE+BE |
| 4 | Valid command publish | PUBLISHED / PUBLISH_FAILED | Implemented; unit-tested |
| 5 | COMMAND_RESULT EXECUTED | State from actualState; pending cleared | Unit-tested |
| 6 | Unsupported operation | 400 | Unit-tested |
| 7 | Legacy v1 equipment+status | Upsert + EXECUTED on match | Unit-tested |
| 8 | IoT readings path | Unchanged | MQTT tests passed |
| 9 | Equipment CRUD removed | Notice on DeviceDetail | Implemented; FE build passed |
| 10 | Live broker E2E | Full 14-step workflow | **NOT RUN** (limitation) |

## Known limitations

- Command timeout uses an in-process scan of commands (`expireOverdueCommands`); fine for modest fleets.
- Client-side pagination only (24 cards/page).
- Super Admin only for PLC APIs (unchanged product rule).
- Nested telemetry parameter objects are stored as JSON; UI flattens both nested and flat shapes.
- Legacy `device_payload_configs` table remains but is not the inventory source.

## Acceptance criteria checklist

- [x] No SWARM equipment inventory CRUD  
- [x] Discovery-driven capabilities  
- [x] Non-optimistic UI state  
- [x] COMMAND_RESULT correlation  
- [x] Additive V8 migration  
- [x] Docs under `docs/plc/`  
- [x] Frontend build  
- [x] PLC + MQTT unit tests  
- [ ] Live MQTT end-to-end in this CI environment  
