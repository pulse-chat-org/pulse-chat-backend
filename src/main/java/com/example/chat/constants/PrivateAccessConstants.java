package com.example.chat.constants;

public final class PrivateAccessConstants {
    public static final String ENABLED_PROPERTY = "${PRIVATE_ACCESS_ENABLED:false}";
    public static final String ALLOWED_UIDS_PROPERTY = "${ALLOWED_FIREBASE_UIDS:}";
    public static final String UID_SEPARATOR = ",";
    public static final String ACCESS_DENIED_CODE = "PRIVATE_ACCESS_DENIED";
    public static final String ACCESS_DENIED_MESSAGE = "This account is not invited to this environment";
    public static final String REGISTRATION_CLOSED_CODE = "REGISTRATION_CLOSED";
    public static final String REGISTRATION_CLOSED_MESSAGE = "Public registration is disabled in this environment";

    private PrivateAccessConstants() {
    }
}
