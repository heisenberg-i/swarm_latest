-- Additive alignment of PLC tables created by the first applied V4 with the current JPA mapping.
-- Does not drop columns or tables. Safe when the current V4 file already created these columns.

ALTER TABLE plants
    ADD COLUMN IF NOT EXISTS plc_enabled BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE plants
    ADD COLUMN IF NOT EXISTS iot_enabled BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS reported_at TIMESTAMP;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS pending_status VARCHAR(32);

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS pending_command_id BIGINT;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS pending_since TIMESTAMP;

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS last_command_error VARCHAR(512);

ALTER TABLE plc_equipment
    ADD COLUMN IF NOT EXISTS last_topic VARCHAR(255);

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'plc_equipment' AND column_name = 'last_reported_at'
    ) THEN
        EXECUTE $sql$
            UPDATE plc_equipment
            SET reported_at = last_reported_at
            WHERE reported_at IS NULL AND last_reported_at IS NOT NULL
        $sql$;
    END IF;
END $$;

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS command_state VARCHAR(32);

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS message_id VARCHAR(128);

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS write_topic VARCHAR(255);

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS publish_error VARCHAR(512);

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS requested_by BIGINT;

ALTER TABLE plc_commands
    ADD COLUMN IF NOT EXISTS acknowledged_at TIMESTAMP;

UPDATE plc_commands
SET command_state = 'SUBMITTED'
WHERE command_state IS NULL;

UPDATE plc_commands
SET message_id = 'legacy-' || id::text
WHERE message_id IS NULL;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'plc_commands' AND column_name = 'publish_state'
    ) AND EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'plc_commands' AND column_name = 'submit_state'
    ) THEN
        EXECUTE $sql$
            UPDATE plc_commands
            SET command_state = COALESCE(command_state, publish_state, submit_state, 'SUBMITTED')
            WHERE command_state IS NULL OR command_state = 'SUBMITTED'
        $sql$;
    END IF;
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'plc_commands' AND column_name = 'mqtt_topic'
    ) THEN
        EXECUTE $sql$
            UPDATE plc_commands
            SET write_topic = mqtt_topic
            WHERE write_topic IS NULL AND mqtt_topic IS NOT NULL
        $sql$;
    END IF;
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'plc_commands' AND column_name = 'error_detail'
    ) THEN
        EXECUTE $sql$
            UPDATE plc_commands
            SET publish_error = error_detail
            WHERE publish_error IS NULL AND error_detail IS NOT NULL
        $sql$;
    END IF;
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'plc_commands' AND column_name = 'actor_user_id'
    ) THEN
        EXECUTE $sql$
            UPDATE plc_commands
            SET requested_by = actor_user_id
            WHERE requested_by IS NULL AND actor_user_id IS NOT NULL
        $sql$;
    END IF;
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'plc_commands' AND column_name = 'acked_at'
    ) THEN
        EXECUTE $sql$
            UPDATE plc_commands
            SET acknowledged_at = acked_at
            WHERE acknowledged_at IS NULL AND acked_at IS NOT NULL
        $sql$;
    END IF;
END $$;

ALTER TABLE plc_commands
    ALTER COLUMN command_state SET DEFAULT 'SUBMITTED';

UPDATE plc_commands SET command_state = 'SUBMITTED' WHERE command_state IS NULL;

ALTER TABLE plc_commands
    ALTER COLUMN command_state SET NOT NULL;

ALTER TABLE plc_commands
    ALTER COLUMN message_id SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_plc_commands_message ON plc_commands (message_id);

CREATE INDEX IF NOT EXISTS idx_plc_commands_created ON plc_commands (created_at);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_plc_equipment_pending_command'
    ) THEN
        ALTER TABLE plc_equipment
            ADD CONSTRAINT fk_plc_equipment_pending_command
            FOREIGN KEY (pending_command_id) REFERENCES plc_commands (id);
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'fk_plc_commands_requested_by'
    ) THEN
        ALTER TABLE plc_commands
            ADD CONSTRAINT fk_plc_commands_requested_by
            FOREIGN KEY (requested_by) REFERENCES users (id);
    END IF;
END $$;
