package com.example.chat.constants;

public final class StorageQuotaConstants {
    public static final String ENABLED = "${MEDIA_STORAGE_QUOTA_ENABLED:false}";
    public static final String INITIALIZE = "${MEDIA_STORAGE_INITIALIZE:false}";
    public static final String USER_LIMIT = "${MEDIA_STORAGE_USER_LIMIT_BYTES:20971520}";
    public static final String GLOBAL_LIMIT = "${MEDIA_STORAGE_GLOBAL_LIMIT_BYTES:209715200}";
    public static final String CLEANUP_ENABLED = "${MEDIA_STORAGE_CLEANUP_ENABLED:false}";
    public static final String CLEANUP_DELAY = "${MEDIA_STORAGE_CLEANUP_DELAY_MS:60000}";
    public static final String CLEANUP_BATCH = "${MEDIA_STORAGE_CLEANUP_BATCH_SIZE:20}";
    public static final String CLEANUP_MAX_ATTEMPTS = "${MEDIA_STORAGE_CLEANUP_MAX_ATTEMPTS:5}";
    public static final String ORPHAN_GRACE = "${MEDIA_STORAGE_ORPHAN_GRACE_SECONDS:900}";
    public static final String GLOBAL = "GLOBAL";
    public static final String USER = "USER";
    public static final String ENVIRONMENT = "environment";
    public static final String UNASSIGNED = "unassigned";
    public static final String RESERVED = "RESERVED";
    public static final String UPLOADED = "UPLOADED";
    public static final String ACTIVE = "ACTIVE";
    public static final String IMPORTED = "IMPORTED";
    public static final String DELETE_PENDING = "DELETE_PENDING";
    public static final int AVATAR_OBJECT_COUNT = 3;
    public static final int KEY_COMPONENT_COUNT = 2;
    public static final String INVALID_CONFIG = "Storage limits, cleanup batch and delays must be positive";
    public static final String NOT_READY = "Storage inventory is not initialized for this bucket";
    public static final String USER_FULL = "Storage limit reached for this account";
    public static final String GLOBAL_FULL = "Storage limit reached for this environment";
    public static final String UPLOAD_EXPIRED = "Avatar upload is no longer available for activation";
    public static final String INITIALIZE_OFFLINE = "Disable media uploads and cleanup on all writers before inventory initialization";
    public static final String VERSIONING_UNSUPPORTED = "Storage quota requires a bucket that has never enabled versioning";
    public static final String CLEANUP_FAILED = "Media cleanup failed; bytes remain reserved";
    public static final String UPLOAD_UNCERTAIN = "S3 upload outcome is uncertain; reservation retained for offline reconciliation";

    private StorageQuotaConstants() {
    }
}
