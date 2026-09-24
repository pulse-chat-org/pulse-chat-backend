package com.example.chat.notification;

import java.util.Map;

public record PushNotification(
        String token,
        String platform,
        Map<String, String> data
) {
    public PushNotification {
        data = Map.copyOf(data);
    }
}