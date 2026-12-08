# SWARM PLC — User Manual

**Audience:** Super Admins operating the SWARM plant application  
**Route:** `/plc`  
**Role required:** `SUPER_ADMIN`  
**Prerequisite:** Plant PLC enabled under **Main Control**

## 1. What the PLC module does

The PLC module monitors industrial equipment connected through a registered PLC / ESP hub device over MQTT.

SWARM does **not** let you create or edit the physical equipment list. The PLC gateway advertises equipment (DISCOVERY) and live state (TELEMETRY). You can send only operations that the PLC advertised.

## 2. Enabling PLC for a plant

1. Sign in as Super Admin.
2. Open **Main Control**.
3. Enable PLC for the plant.
4. Open **PLC** in the sidebar.

If no plant has PLC enabled, the PLC page shows that PLC is disabled. Disabling PLC does **not** stop field equipment.

## 3. Dashboard overview

The PLC page shows:

- Counts calculated from discovered equipment: total, AUTO, MANUAL, other/unknown mode, RUNNING, STOPPED/OFF, FAULT, stale.
- Plant filter, search, mode filter, status filter.
- Equipment cards (paginated).
- A detail panel for the selected equipment.

Counts and cards update about every 8 seconds while the page is open.

## 4. Equipment cards

Each card shows, when available:

- Name and equipment ID  
- Type  
- Control mode (AUTO / MANUAL / UNKNOWN / other)  
- Status (RUNNING, OFF, FAULT, …)  
- A few live parameters  
- Device and plant  
- Last update time  
- Stale indicator (no fresh telemetry for ~60 seconds)  
- Pending command hint (request in flight — not actual state)

Select a card to open the detail panel.

## 5. AUTO and MANUAL modes

Modes come from the PLC (`controlMode` in telemetry or discovery defaults).

- **AUTO** — the PLC runs automatic logic. Available operations still come only from discovery (for example threshold updates or mode change if advertised).
- **MANUAL** — operator-driven operations advertised by the PLC (for example START/STOP).
- **UNKNOWN** — mode not yet reported.

SWARM never invents a mode. Clicking a button does **not** change the displayed mode until the PLC confirms.

## 6. Statuses

Typical statuses include RUNNING, STOPPED, OFF, IDLE, FAULT, and legacy ON/OFF/OPEN/CLOSED. Missing status is shown as UNKNOWN.

## 7. Discovery process

1. Commission the PLC device in Control Center (identity, MQTT topics, secrets).
2. Ensure the plant has PLC enabled.
3. The gateway publishes a DISCOVERY message.
4. Equipment appears on `/plc` automatically.
5. TELEMETRY updates live parameters and status.

There is no “Add equipment” screen in SWARM.

## 8. Viewing and running operations

1. Select equipment.
2. Open **Advertised operations**.
3. Choose an operation the PLC published.
4. Fill the generated parameter form (types, required fields, min/max, enums).
5. Confirm the dialog.
6. SWARM submits the command to the backend; the backend publishes MQTT.

If no operations are listed, wait for DISCOVERY (or the equipment has empty `supportedOperations`).

## 9. Command lifecycle feedback

After submit you may see:

| State | Meaning |
|-------|---------|
| Submitted | Stored in SWARM |
| Publishing / Published | MQTT publish attempted/succeeded |
| Accepted | PLC accepted the command |
| Executed | PLC reported execution (or legacy status match) |
| Rejected / Failed | PLC refused or failed |
| Publish failed | MQTT disabled or broker error |
| Timed out | No result before expiry |

Actual equipment status on the card changes only from TELEMETRY or authoritative `actualState` on COMMAND_RESULT.

## 10. Offline / stale equipment

Stale cards mean SWARM has not received recent telemetry. Check device power, broker, topics, and credentials. Equipment marked not present disappeared from a newer FULL inventory snapshot; history is kept.

## 11. Troubleshooting

| Problem | What to check |
|---------|----------------|
| PLC page empty / disabled | Main Control → plant PLC enabled |
| Access denied on old schema editor | Equipment CRUD was removed; use `/plc` |
| No operations | DISCOVERY must include `supportedOperations` |
| Command publish failed | `MQTT_ENABLED`, broker URL, network |
| State does not change after click | Wait for COMMAND_RESULT / TELEMETRY — expected |
| 403 on APIs | Must be Super Admin plant user |

## 12. PLC payload protocol (not IoT)

On the PLC page and on PLC device detail in Control Center you will see a **PLC payload protocol** panel with tabs for:

- DISCOVERY (PLC → SWARM)  
- TELEMETRY (PLC → SWARM)  
- COMMAND (SWARM → PLC)  
- COMMAND_RESULT (PLC → SWARM)  

This is **not** the IoT sensor `readings[]` payload. Pure PLC devices no longer show an “Expected IoT payload” block as if it were the PLC contract.

## 13. What was removed

Equipment schema CRUD (add/remove equipment, fields, commands) is replaced by discovery-driven inventory plus the PLC protocol reference. Device registration and MQTT provisioning remain.
