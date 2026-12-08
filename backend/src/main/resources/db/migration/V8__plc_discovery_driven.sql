-- Discovery-driven PLC equipment and richer command lifecycle.
-- Additive only. Does not drop columns or erase history. Does not alter IoT tables.

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS name VARCHAR(128);

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS equipment_type VARCHAR(64);

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS control_mode VARCHAR(32);

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS capabilities JSONB;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS capability_version INTEGER;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS inventory_version INTEGER;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS present BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS retired_at TIMESTAMP;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS last_telemetry_at TIMESTAMP;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS last_discovery_at TIMESTAMP;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS accepted_parameters JSONB;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS discovery_message_id VARCHAR(128);

CREATE INDEX IF NOT EXISTS idx_plc_equipment_present
    ON plc_equipment (device_id, present);

CREATE INDEX IF NOT EXISTS idx_plc_equipment_telemetry
    ON plc_equipment (plant_id, last_telemetry_at DESC);

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS operation_id VARCHAR(64);

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS parameters JSONB;

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS expires_at TIMESTAMP;

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS result_payload JSONB;

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS error_code VARCHAR(64);

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS error_message VARCHAR(512);

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS accepted_at TIMESTAMP;

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS executed_at TIMESTAMP;

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS timed_out_at TIMESTAMP;

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS in_reply_to VARCHAR(128);

CREATE INDEX IF NOT EXISTS idx_plc_commands_equipment
    ON plc_commands (device_id, equipment, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_plc_commands_state
    ON plc_commands (command_state, created_at DESC);
