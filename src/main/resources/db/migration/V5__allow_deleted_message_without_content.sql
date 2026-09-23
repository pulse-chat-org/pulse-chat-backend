ALTER TABLE messages
    DROP CONSTRAINT ck_messages_text_content;

ALTER TABLE messages
    ADD CONSTRAINT ck_messages_text_content
        CHECK (
            status = 'DELETED'
            OR message_type <> 'TEXT'
            OR NULLIF(btrim(content), '') IS NOT NULL
        );
