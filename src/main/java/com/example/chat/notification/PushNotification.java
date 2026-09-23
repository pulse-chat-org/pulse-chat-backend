package com.example.chat.notification;

import java.util.Map;

public record PushNotification(
        String token,
        Map<String, String> data
) {
    public PushNotification {
        data = Map.copyOf(data);
    }
}
