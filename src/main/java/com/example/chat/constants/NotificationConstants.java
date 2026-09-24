package com.example.chat.constants;

public final class NotificationConstants {

    public static final String APP_TITLE = "Pulse Chat";
    public static final String NEW_MESSAGE_BODY = "You have a new message";
    public static final String SEND_FAILED = "Firebase failed to send push notification";
    public static final String EVENT_ID = "eventId";
    public static final String EVENT_TYPE = "eventType";
    public static final String AGGREGATE_ID = "aggregateId";
    public static final String APNS_PRIORITY_HEADER = "apns-priority";
    public static final String APNS_ALERT_PRIORITY = "10";
    public static final String APNS_BACKGROUND_PRIORITY = "5";
    public static final String APNS_PUSH_TYPE_HEADER = "apns-push-type";
    public static final String APNS_ALERT_PUSH_TYPE = "alert";
    public static final String APNS_BACKGROUND_PUSH_TYPE = "background";
    public static final String FALLBACK_MESSAGE_BODY = "Sent you a message";
    public static final String DELETED_MESSAGE_BODY = "This message was deleted";
    public static final String APNS_COLLAPSE_ID_HEADER = "apns-collapse-id";
    public static final String ANDROID_MESSAGE_CHANNEL_ID = "messages";
    public static final String ANDROID_NOTIFICATION_ICON = "ic_notification";
    private NotificationConstants() {
    }
}
