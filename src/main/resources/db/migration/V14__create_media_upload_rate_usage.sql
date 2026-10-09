CREATE TABLE media_upload_rate_usage (
    scope varchar(20) NOT NULL CHECK (scope IN ('GLOBAL', 'USER')),
    subject varchar(64) NOT NULL,
    window_start bigint NOT NULL CHECK (window_start >= 0),
    used_count bigint NOT NULL CHECK (used_count >= 0),
    PRIMARY KEY (scope, subject)
);
