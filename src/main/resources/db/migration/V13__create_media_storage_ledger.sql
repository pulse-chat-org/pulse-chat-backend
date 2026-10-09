CREATE TABLE media_storage_usage (
    scope varchar(20) NOT NULL CHECK (scope IN ('GLOBAL', 'USER')),
    subject varchar(64) NOT NULL,
    used_bytes bigint NOT NULL DEFAULT 0 CHECK (used_bytes >= 0),
    initialized boolean NOT NULL DEFAULT false,
    bucket_name varchar(255),
    PRIMARY KEY (scope, subject)
);

INSERT INTO media_storage_usage (scope, subject) VALUES ('GLOBAL', 'environment');

CREATE TABLE media_storage_objects (
    object_key varchar(1024) PRIMARY KEY,
    bundle_key varchar(1024),
    owner_subject varchar(64) NOT NULL,
    byte_size bigint NOT NULL CHECK (byte_size >= 0),
    state varchar(20) NOT NULL
        CHECK (state IN ('RESERVED', 'UPLOADED', 'ACTIVE', 'IMPORTED', 'DELETE_PENDING')),
    created_at timestamp NOT NULL DEFAULT timezone('UTC', now()),
    cleanup_at timestamp NOT NULL DEFAULT timezone('UTC', now()),
    cleanup_attempts integer NOT NULL DEFAULT 0 CHECK (cleanup_attempts >= 0)
);

CREATE INDEX ix_media_storage_bundle ON media_storage_objects (bundle_key);
CREATE INDEX ix_media_storage_cleanup ON media_storage_objects (cleanup_at, object_key)
    WHERE state = 'DELETE_PENDING';
CREATE INDEX ix_media_storage_unattached ON media_storage_objects (created_at, object_key)
    WHERE state = 'UPLOADED';
CREATE INDEX ix_users_avatar_object_key ON users (avatar_object_key)
    WHERE avatar_object_key IS NOT NULL;
