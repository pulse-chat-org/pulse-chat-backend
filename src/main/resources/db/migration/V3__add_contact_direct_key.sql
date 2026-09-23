ALTER TABLE contacts
    ADD COLUMN direct_key varchar(73);

WITH ranked_contacts AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY
                   CASE
                       WHEN owner_id::text < contact_user_id::text
                           THEN owner_id::text || ':' || contact_user_id::text
                       ELSE contact_user_id::text || ':' || owner_id::text
                   END
               ORDER BY created_at, id
           ) AS row_number
    FROM contacts
)
DELETE FROM contacts
WHERE id IN (
    SELECT id
    FROM ranked_contacts
    WHERE row_number > 1
);

UPDATE contacts
SET direct_key = CASE
    WHEN owner_id::text < contact_user_id::text
        THEN owner_id::text || ':' || contact_user_id::text
    ELSE contact_user_id::text || ':' || owner_id::text
END;

ALTER TABLE contacts
    ALTER COLUMN direct_key SET NOT NULL,
    ADD CONSTRAINT uk_contact_direct_key UNIQUE (direct_key);
