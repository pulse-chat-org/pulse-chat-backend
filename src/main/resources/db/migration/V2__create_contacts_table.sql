CREATE TABLE IF NOT EXISTS contacts (
    id uuid PRIMARY KEY,
    owner_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    contact_user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    alias varchar(100),
    created_at timestamp NOT NULL DEFAULT now(),
    updated_at timestamp NOT NULL DEFAULT now(),
    CONSTRAINT uk_owner_contact_user UNIQUE (owner_id, contact_user_id)
);
