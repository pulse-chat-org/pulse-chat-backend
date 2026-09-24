ALTER TABLE messages
    DROP CONSTRAINT ck_messages_status;

UPDATE messages
SET status = 'CREATED'
WHERE status = 'ACTIVE';

ALTER TABLE messages
    ALTER COLUMN status SET DEFAULT 'CREATED';

ALTER TABLE messages
    ADD CONSTRAINT ck_messages_status
        CHECK (status IN ('CREATED', 'EDITED', 'DELETED'));
