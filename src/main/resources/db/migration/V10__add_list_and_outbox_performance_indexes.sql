CREATE INDEX idx_contacts_owner_created
    ON contacts (owner_id, created_at DESC, id DESC);

CREATE INDEX idx_contacts_target_created
    ON contacts (contact_user_id, created_at DESC, id DESC);

CREATE INDEX idx_conversations_list_order
    ON conversations (last_message_at DESC NULLS LAST, created_at DESC, id DESC);

CREATE INDEX idx_outbox_ready_with_leases
    ON notification_outbox (available_at, created_at, id)
    WHERE status IN ('PENDING', 'RETRY', 'PROCESSING');

CREATE INDEX idx_outbox_recipient_pending_order
    ON notification_outbox (recipient_id, created_at, id)
    WHERE status IN ('PENDING', 'RETRY', 'PROCESSING');
