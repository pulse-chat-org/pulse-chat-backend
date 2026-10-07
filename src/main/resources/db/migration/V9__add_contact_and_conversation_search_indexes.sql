CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE INDEX idx_users_username_trgm
    ON users USING GIN (LOWER(username) gin_trgm_ops);

CREATE INDEX idx_users_full_name_trgm
    ON users USING GIN (
        LOWER(COALESCE(first_name, '') || ' ' || COALESCE(last_name, '')) gin_trgm_ops
    );

CREATE INDEX idx_contacts_alias_trgm
    ON contacts USING GIN (LOWER(COALESCE(alias, '')) gin_trgm_ops);
