CREATE TABLE media_upload_quota_usage (
    quota_date date NOT NULL,
    scope varchar(20) NOT NULL CHECK (scope IN ('GLOBAL', 'USER')),
    subject varchar(64) NOT NULL,
    used_count bigint NOT NULL CHECK (used_count > 0),
    PRIMARY KEY (quota_date, scope, subject)
);
