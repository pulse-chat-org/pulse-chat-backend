package com.example.chat.constants;

public final class MessageConstants {

    public static final int DEFAULT_PAGE_SIZE = 30;
    public static final String DEFAULT_PAGE_SIZE_TEXT = "30";
    public static final int MAX_PAGE_SIZE = 100;
    public static final String CREATED_EVENT = "MESSAGE_CREATED";
    public static final String UPDATED_EVENT = "MESSAGE_UPDATED";
    public static final String DELETED_EVENT = "MESSAGE_DELETED";
    public static final String DELIVERED_EVENT = "MESSAGE_DELIVERED";
    public static final String READ_EVENT = "MESSAGE_READ";
    public static final String EVENT_MESSAGE_ID = "messageId";
    public static final String EVENT_CONVERSATION_ID = "conversationId";
    public static final String EVENT_SENDER_ID = "senderId";
    public static final String EVENT_MESSAGE_TYPE = "messageType";
    public static final String EVENT_VERSION = "version";
    public static final String EVENT_USER_ID = "userId";
    public static final String EVENT_HAS_SNAPSHOT = "hasSnapshot";
    public static final String EVENT_CLIENT_MESSAGE_ID = "clientMessageId";
    public static final String EVENT_REPLY_TO_MESSAGE_ID = "replyToMessageId";
    public static final String EVENT_CONTENT = "content";
    public static final String EVENT_STATUS = "status";
    public static final String EVENT_CREATED_AT = "createdAt";
    public static final String EVENT_EDITED_AT = "editedAt";
    public static final String EVENT_DELETED_AT = "deletedAt";
    public static final int MAX_REALTIME_CONTENT_BYTES = 2500;
    public static final int MAX_NOTIFICATION_CONTENT_CHARACTERS = 160;
    public static final String NOTIFICATION_CONTENT_SUFFIX = "...";
    public static final String EVENT_SENDER_NAME = "senderName";
    public static final String EVENT_SENDER_AVATAR_URL = "senderAvatarUrl";

    private MessageConstants() {
    }
    public static final String DEFAULT_NEWER_TEXT = "false";
}
