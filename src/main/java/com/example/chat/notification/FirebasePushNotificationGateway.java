package com.example.chat.notification;

import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.MessagingErrorCode;

public class FirebasePushNotificationGateway implements PushNotificationGateway {

    private final FirebaseMessaging firebaseMessaging;

    public FirebasePushNotificationGateway(FirebaseMessaging firebaseMessaging) {
        this.firebaseMessaging = firebaseMessaging;
    }

    @Override
    public String send(PushNotification notification) {
        Message message = Message.builder()
                .setToken(notification.token())
                .putAllData(notification.data())
                .build();
        try {
            return firebaseMessaging.send(message);
        } catch (FirebaseMessagingException exception) {
            MessagingErrorCode errorCode = exception.getMessagingErrorCode();
            boolean invalidToken = errorCode == MessagingErrorCode.UNREGISTERED
                    || errorCode == MessagingErrorCode.SENDER_ID_MISMATCH;
            throw new PushNotificationException(
                    "Firebase failed to send push notification",
                    exception,
                    invalidToken
            );
        }
    }
}
