package com.example.chat.notification;

import java.util.Map;
import java.util.UUID;

public record ClaimedOutboxEvent(
        UUID id,
        int attempt,
        String eventType,
        UUID aggregateId,
        UUID recipientId,
        Map<String, Object> payload
) {
    public ClaimedOutboxEvent {
        payload = Map.copyOf(payload);
    }
}
