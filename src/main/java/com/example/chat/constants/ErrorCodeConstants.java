package com.example.chat.constants;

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

    private ErrorCodeConstants() {
    }
}
