package com.example.chat.notification;

public interface PushNotificationGateway {

    String send(PushNotification notification);
}
