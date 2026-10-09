package com.example.chat.constants;

import java.util.Map;

public final class ErrorCodeConstants {

    public static final String BAD_REQUEST = "BAD_REQUEST";
    public static final String EMAIL_EXISTS = "EMAIL_EXISTS";
    public static final String USERNAME_EXISTS = "USERNAME_EXISTS";
    public static final String INVALID_CREDENTIALS = "INVALID_CREDENTIALS";
    public static final String INVALID_TOKEN = "INVALID_TOKEN";
    public static final String INVALID_REFRESH_TOKEN = "INVALID_REFRESH_TOKEN";
    public static final String NO_TOKEN = "NO_TOKEN";
    public static final String NO_REFRESH_TOKEN = "NO_REFRESH_TOKEN";
    public static final String NO_API_KEY = "NO_API_KEY";
    public static final String REFRESH_FAILED = "REFRESH_FAILED";
    public static final String FIREBASE_ERROR = "FIREBASE_ERROR";
    public static final String SERVER_ERROR = "SERVER_ERROR";
    public static final String MEDIA_USER_STORAGE_LIMIT = "MEDIA_USER_STORAGE_LIMIT";
    public static final String MEDIA_GLOBAL_STORAGE_LIMIT = "MEDIA_GLOBAL_STORAGE_LIMIT";
    public static final String MEDIA_USER_DAILY_UPLOAD_LIMIT = "MEDIA_USER_DAILY_UPLOAD_LIMIT";
    public static final String MEDIA_GLOBAL_DAILY_UPLOAD_LIMIT = "MEDIA_GLOBAL_DAILY_UPLOAD_LIMIT";
    public static final String MEDIA_USER_UPLOAD_RATE_LIMIT = "MEDIA_USER_UPLOAD_RATE_LIMIT";
    public static final String MEDIA_GLOBAL_UPLOAD_RATE_LIMIT = "MEDIA_GLOBAL_UPLOAD_RATE_LIMIT";
    public static final Map<String, String> MEDIA_QUOTA_CODES = Map.of(
            StorageQuotaConstants.USER_FULL, MEDIA_USER_STORAGE_LIMIT,
            StorageQuotaConstants.GLOBAL_FULL, MEDIA_GLOBAL_STORAGE_LIMIT,
            UploadQuotaConstants.USER_LIMIT_REACHED, MEDIA_USER_DAILY_UPLOAD_LIMIT,
            UploadQuotaConstants.GLOBAL_LIMIT_REACHED, MEDIA_GLOBAL_DAILY_UPLOAD_LIMIT,
            UploadRateLimitConstants.USER_LIMIT_REACHED, MEDIA_USER_UPLOAD_RATE_LIMIT,
            UploadRateLimitConstants.GLOBAL_LIMIT_REACHED, MEDIA_GLOBAL_UPLOAD_RATE_LIMIT);

    private ErrorCodeConstants() {
    }
}
