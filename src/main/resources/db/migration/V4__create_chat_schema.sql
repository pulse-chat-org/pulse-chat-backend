ALTER TABLE devices
    ADD COLUMN app_instance_id varchar(255),
    ADD COLUMN fcm_token varchar(512),
    ADD COLUMN enabled boolean NOT NULL DEFAULT true,
    ADD COLUMN token_updated_at timestamp,
    ADD COLUMN last_seen_at timestamp;

UPDATE devices
SET app_instance_id = device_id,
    last_seen_at = last_login_at;

ALTER TABLE devices
    ALTER COLUMN app_instance_id SET NOT NULL,
    ADD CONSTRAINT uk_devices_app_instance_id UNIQUE (app_instance_id);

CREATE UNIQUE INDEX uk_devices_fcm_token
    ON devices (fcm_token)
    WHERE fcm_token IS NOT NULL;

CREATE INDEX idx_devices_user_enabled
    ON devices (user_id, enabled);

CREATE TABLE conversations (
    id uuid PRIMARY KEY,
    type varchar(20) NOT NULL,
    direct_key varchar(73),
    title varchar(150),
    created_by uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    last_message_id uuid,
    last_message_at timestamp,
    created_at timestamp NOT NULL DEFAULT now(),
    updated_at timestamp NOT NULL DEFAULT now(),
    CONSTRAINT ck_conversations_type
        CHECK (type IN ('DIRECT', 'GROUP')),
    CONSTRAINT ck_conversations_direct_key
        CHECK (
            (type = 'DIRECT' AND direct_key IS NOT NULL)
            OR (type = 'GROUP' AND direct_key IS NULL)
        ),
    CONSTRAINT uk_conversations_direct_key UNIQUE (direct_key)
);

CREATE INDEX idx_conversations_last_message
    ON conversations (last_message_at DESC, id DESC);

CREATE TABLE conversation_participants (
    conversation_id uuid NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role varchar(20) NOT NULL DEFAULT 'MEMBER',
    joined_at timestamp NOT NULL DEFAULT now(),
    left_at timestamp,
    last_read_message_id uuid,
    last_read_at timestamp,
    muted_until timestamp,
    PRIMARY KEY (conversation_id, user_id),
    CONSTRAINT ck_conversation_participants_role
        CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER'))
);

CREATE INDEX idx_conversation_participants_user
    ON conversation_participants (user_id, conversation_id);

CREATE TABLE messages (
    id uuid PRIMARY KEY,
    conversation_id uuid NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    sender_id uuid NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    reply_to_message_id uuid REFERENCES messages(id) ON DELETE SET NULL,
    client_message_id varchar(100) NOT NULL,
    message_type varchar(20) NOT NULL DEFAULT 'TEXT',
    content text,
    status varchar(20) NOT NULL DEFAULT 'ACTIVE',
    created_at timestamp NOT NULL DEFAULT now(),
    edited_at timestamp,
    deleted_at timestamp,
    CONSTRAINT uk_messages_sender_client_message
        UNIQUE (sender_id, client_message_id),
    CONSTRAINT ck_messages_type
        CHECK (message_type IN ('TEXT', 'IMAGE', 'FILE', 'SYSTEM')),
    CONSTRAINT ck_messages_status
        CHECK (status IN ('ACTIVE', 'EDITED', 'DELETED')),
    CONSTRAINT ck_messages_text_content
        CHECK (message_type <> 'TEXT' OR NULLIF(btrim(content), '') IS NOT NULL)
);

CREATE INDEX idx_messages_conversation_created
    ON messages (conversation_id, created_at DESC, id DESC);

CREATE INDEX idx_messages_sender_created
    ON messages (sender_id, created_at DESC);

ALTER TABLE conversations
    ADD CONSTRAINT fk_conversations_last_message
        FOREIGN KEY (last_message_id) REFERENCES messages(id) ON DELETE SET NULL;

ALTER TABLE conversation_participants
    ADD CONSTRAINT fk_conversation_participants_last_read_message
        FOREIGN KEY (last_read_message_id) REFERENCES messages(id) ON DELETE SET NULL;

CREATE TABLE notification_outbox (
    id uuid PRIMARY KEY,
    event_type varchar(50) NOT NULL,
    aggregate_id uuid NOT NULL,
    recipient_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    payload jsonb NOT NULL,
    status varchar(20) NOT NULL DEFAULT 'PENDING',
    attempts integer NOT NULL DEFAULT 0,
    available_at timestamp NOT NULL DEFAULT now(),
    created_at timestamp NOT NULL DEFAULT now(),
    processed_at timestamp,
    last_error text,
    CONSTRAINT ck_notification_outbox_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'RETRY', 'FAILED')),
    CONSTRAINT ck_notification_outbox_attempts
        CHECK (attempts >= 0)
);

CREATE INDEX idx_notification_outbox_dispatch
    ON notification_outbox (status, available_at, created_at)
    WHERE status IN ('PENDING', 'RETRY');

CREATE INDEX idx_notification_outbox_recipient_created
    ON notification_outbox (recipient_id, created_at DESC);
