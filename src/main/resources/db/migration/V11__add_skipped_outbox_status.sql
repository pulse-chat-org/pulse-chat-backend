ALTER TABLE notification_outbox
    DROP CONSTRAINT ck_notification_outbox_status;

ALTER TABLE notification_outbox
    ADD CONSTRAINT ck_notification_outbox_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'SKIPPED', 'RETRY', 'FAILED'));
