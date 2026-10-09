package com.example.chat.constants;

import java.time.ZoneOffset;

public final class UploadQuotaConstants {
    public static final String ENABLED_PROPERTY = "${MEDIA_UPLOAD_QUOTA_ENABLED:false}";
    public static final String USER_DAILY_LIMIT_PROPERTY = "${MEDIA_UPLOAD_USER_DAILY_LIMIT:20}";
    public static final String GLOBAL_DAILY_LIMIT_PROPERTY = "${MEDIA_UPLOAD_GLOBAL_DAILY_LIMIT:100}";
    public static final String GLOBAL_SCOPE = "GLOBAL";
    public static final String USER_SCOPE = "USER";
    public static final String GLOBAL_SUBJECT = "environment";
    public static final ZoneOffset DAY_ZONE = ZoneOffset.UTC;
    public static final String INVALID_LIMIT = "Media upload daily limits must be positive";
    public static final String USER_LIMIT_REACHED = "Daily upload limit reached for this account";
    public static final String GLOBAL_LIMIT_REACHED = "Daily upload limit reached for this environment";

    private UploadQuotaConstants() {
    }
}
