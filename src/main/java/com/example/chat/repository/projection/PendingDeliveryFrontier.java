package com.example.chat.repository.projection;

import java.time.LocalDateTime;
import java.util.UUID;

public interface PendingDeliveryFrontier {

    UUID getMessageId();

    UUID getConversationId();

    LocalDateTime getCreatedAt();
}
