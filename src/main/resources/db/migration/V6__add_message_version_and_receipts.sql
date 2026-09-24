ALTER TABLE messages
    ADD COLUMN version INTEGER NOT NULL DEFAULT 1;

CREATE TABLE message_receipts (
    message_id UUID NOT NULL,
    user_id UUID NOT NULL,
    delivered_version INTEGER NOT NULL DEFAULT 0,
    read_version INTEGER NOT NULL DEFAULT 0,
    delivered_at TIMESTAMP,
    read_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_message_receipts
        PRIMARY KEY (message_id, user_id),

    CONSTRAINT fk_message_receipts_message
        FOREIGN KEY (message_id)
        REFERENCES messages(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_message_receipts_user
        FOREIGN KEY (user_id)
        REFERENCES users(id)
        ON DELETE CASCADE,

    CONSTRAINT chk_message_receipts_delivered_version
        CHECK (delivered_version >= 0),

    CONSTRAINT chk_message_receipts_read_version
        CHECK (read_version >= 0),

    CONSTRAINT chk_message_receipts_read_not_ahead
        CHECK (read_version <= delivered_version)
);

CREATE INDEX idx_message_receipts_user_id
    ON message_receipts(user_id);

CREATE INDEX idx_message_receipts_message_versions
    ON message_receipts(message_id, delivered_version, read_version);