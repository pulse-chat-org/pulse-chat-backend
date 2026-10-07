package com.example.chat.dto;

import com.example.chat.model.ConversationType;

import java.time.LocalDateTime;
import java.util.UUID;

public record ConversationResponse(
        UUID id,
        ConversationType type,
        String title,
        UUID otherUserId,
        String otherUsername,
        String otherFirstName,
        String otherLastName,
        String otherAvatarUrl,
        boolean otherUserOnline,
        LocalDateTime otherUserLastSeenAt,
        MessageResponse lastMessage,
        long unreadCount,
        LocalDateTime lastMessageAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
