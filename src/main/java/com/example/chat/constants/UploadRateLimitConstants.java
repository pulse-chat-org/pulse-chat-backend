package com.example.chat.constants;

public final class UploadRateLimitConstants {
    public static final String ENABLED_PROPERTY = "${MEDIA_UPLOAD_RATE_LIMIT_ENABLED:true}";
    public static final String USER_LIMIT_PROPERTY = "${MEDIA_UPLOAD_USER_PER_MINUTE_LIMIT:5}";
    public static final String GLOBAL_LIMIT_PROPERTY = "${MEDIA_UPLOAD_GLOBAL_PER_MINUTE_LIMIT:20}";
    public static final long WINDOW_SECONDS = 60;
    public static final long MINIMUM_RETRY_SECONDS = 1;
    public static final String INVALID_LIMIT = "Media upload per-minute limits must be positive";
    public static final String USER_LIMIT_REACHED = "Upload rate limit reached for this account";
    public static final String GLOBAL_LIMIT_REACHED = "Upload rate limit reached for this environment";

    private UploadRateLimitConstants() {
    }
}
