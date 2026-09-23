package com.example.chat.constants;

public final class FirebaseConstants {

    public static final String UID_REQUEST_ATTRIBUTE = "firebaseUid";
    public static final int REST_TIMEOUT_SECONDS = 10;
    public static final String PASSWORD_SIGN_IN_URL =
            "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=";
    public static final String REFRESH_TOKEN_URL =
            "https://securetoken.googleapis.com/v1/token?key=";

    private FirebaseConstants() {
    }
}
