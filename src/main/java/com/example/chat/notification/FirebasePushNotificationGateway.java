package com.example.chat.notification;

import com.example.chat.constants.DevicePlatformConstants;
import com.example.chat.constants.MessageConstants;
import com.example.chat.constants.NotificationConstants;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.ApnsConfig;
import com.google.firebase.messaging.Aps;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;
import com.google.firebase.messaging.Notification;

public class FirebasePushNotificationGateway implements PushNotificationGateway {

    private final FirebaseMessaging firebaseMessaging;

    public FirebasePushNotificationGateway(FirebaseMessaging firebaseMessaging) {
        this.firebaseMessaging = firebaseMessaging;
    }

    @Override
    public String send(PushNotification notification) {
        String conversationId = notification.data().get(
                MessageConstants.EVENT_CONVERSATION_ID
        );
        String senderName = notification.data().get(MessageConstants.EVENT_SENDER_NAME);
        String content = notification.data().get(MessageConstants.EVENT_CONTENT);
        String notificationTitle = hasText(senderName)
                ? senderName
                : NotificationConstants.APP_TITLE;
        String notificationBody = hasText(content)
                ? content
                : NotificationConstants.NEW_MESSAGE_BODY;
        Message.Builder builder = Message.builder()
                .setToken(notification.token())
                .putAllData(notification.data());
        String eventType = notification.data().get(NotificationConstants.EVENT_TYPE);

        if (MessageConstants.CREATED_EVENT.equals(eventType)) {
            if (DevicePlatformConstants.ANDROID.equals(notification.platform())) {
                builder.setAndroidConfig(createAndroidDataConfig());
            } else if (DevicePlatformConstants.IOS.equals(notification.platform())) {
                builder.setNotification(
                        Notification.builder()
                                .setTitle(notificationTitle)
                                .setBody(notificationBody)
                                .build()
                );
                builder.setApnsConfig(createIosConfig(conversationId));
            }
        } else if (DevicePlatformConstants.ANDROID.equals(notification.platform())) {
            builder.setAndroidConfig(createAndroidDataConfig());
        } else if (DevicePlatformConstants.IOS.equals(notification.platform())) {
            builder.setApnsConfig(createIosBackgroundConfig());
        }

        Message message = builder.build();
        try {
            return firebaseMessaging.send(message);
        } catch (FirebaseMessagingException exception) {
            MessagingErrorCode errorCode = exception.getMessagingErrorCode();
            boolean invalidToken = errorCode == MessagingErrorCode.UNREGISTERED
                    || errorCode == MessagingErrorCode.SENDER_ID_MISMATCH;
            String failureCode = NotificationConstants.SEND_FAILED;
            if (errorCode != null) {
                failureCode = errorCode.name();
            } else if (exception.getErrorCode() != null) {
                failureCode = exception.getErrorCode().name();
            }
            throw new PushNotificationException(
                    failureCode,
                    exception,
                    invalidToken
            );
        }
    }



    private ApnsConfig createIosConfig(String conversationId) {
        return ApnsConfig.builder()
                .putHeader(
                        NotificationConstants.APNS_PRIORITY_HEADER,
                        NotificationConstants.APNS_ALERT_PRIORITY
                )
                .putHeader(
                        NotificationConstants.APNS_PUSH_TYPE_HEADER,
                        NotificationConstants.APNS_ALERT_PUSH_TYPE
                )
                .setAps(
                        Aps.builder()
                                .setThreadId(conversationId)
                                .setMutableContent(true)
                                .setContentAvailable(true)
                                .build()
                )
                .build();
    }

    private AndroidConfig createAndroidDataConfig() {
        return AndroidConfig.builder()
                .setPriority(AndroidConfig.Priority.HIGH)
                .build();
    }

    private ApnsConfig createIosBackgroundConfig() {
        return ApnsConfig.builder()
                .putHeader(
                        NotificationConstants.APNS_PRIORITY_HEADER,
                        NotificationConstants.APNS_BACKGROUND_PRIORITY
                )
                .putHeader(
                        NotificationConstants.APNS_PUSH_TYPE_HEADER,
                        NotificationConstants.APNS_BACKGROUND_PUSH_TYPE
                )
                .setAps(
                        Aps.builder()
                                .setContentAvailable(true)
                                .build()
                )
                .build();
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
