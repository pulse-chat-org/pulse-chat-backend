package com.example.chat.constants;

public final class ErrorMessageConstants {
    public static final String REFRESH_UNAVAILABLE = "Token refresh is temporarily unavailable";

    public static final String USER_NOT_FOUND = "User not found";
    public static final String CONTACT_NOT_FOUND = "Contact not found";
    public static final String CONVERSATION_NOT_FOUND = "Conversation not found";
    public static final String MESSAGE_NOT_FOUND = "Message not found";
    public static final String MESSAGE_RECEIPT_NOT_FOUND = "Message receipt not found";
    public static final String INVALID_MESSAGE_VERSION = "Invalid message version";
    public static final String INVALID_MESSAGE_CURSOR = "Invalid message cursor";
    public static final String INVALID_CONTACT_CURSOR = "Invalid contact cursor";
    public static final String INVALID_CONVERSATION_CURSOR = "Invalid conversation cursor";
    public static final String CLIENT_MESSAGE_ID_IN_USE = "Client message ID is already in use";
    public static final String DELETED_MESSAGE_EDIT = "Deleted message cannot be edited";
    public static final String MESSAGE_CONVERSATION_MISMATCH = "Message does not belong to conversation";
    public static final String MESSAGE_OWNER_REQUIRED = "Only the sender can change this message";
    public static final String REPLY_MESSAGE_NOT_FOUND = "Reply message not found";
    public static final String DEVICE_NOT_FOUND = "Device not found";
    public static final String MISSING_BEARER_TOKEN = "Missing Authorization Bearer token";
    public static final String INVALID_OR_EXPIRED_TOKEN = "Invalid or expired token";
    public static final String INVALID_CREDENTIALS = "Invalid username or password";
    public static final String FIREBASE_API_KEY_NOT_CONFIGURED = "FIREBASE_WEB_API_KEY not configured";
    public static final String AVATAR_EMPTY =
            "Avatar file must not be empty";
    public static final String MEDIA_UPLOAD_DISABLED =
            "Media uploads are disabled";
    public static final String AVATAR_TOO_LARGE =
            "Avatar file must not exceed 5 MB";
    public static final String AVATAR_TYPE_UNSUPPORTED =
            "Avatar must be JPEG, PNG, or WebP";
    public static final String AVATAR_UPLOAD_FAILED =
            "Unable to upload avatar";
    public static final String AVATAR_DELETE_FAILED =
            "Unable to delete avatar";

    private ErrorMessageConstants() {
    }
}
