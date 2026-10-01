package com.example.chat.dto;

import com.example.chat.model.MessageStatus;
import com.example.chat.model.MessageTransferStatus;
import com.example.chat.model.MessageType;

import java.time.LocalDateTime;
import java.util.UUID;

public record MessageResponse(
        UUID id,
        UUID conversationId,
        UUID senderId,
        UUID replyToMessageId,
        String clientMessageId,
        MessageType messageType,
        String content,
        MessageStatus status,
        int version,
        MessageTransferSummary transfer,
        MessageTransferStatus recipientTransferStatus,
        LocalDateTime createdAt,
        LocalDateTime editedAt,
        LocalDateTime deletedAt,
        boolean sentByCurrentUser
) {
}
