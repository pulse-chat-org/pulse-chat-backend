package com.example.chat.dto;

import com.example.chat.model.MessageType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record MessageCreateRequest(
        @NotBlank @Size(max = 100) String clientMessageId,
        @NotBlank @Size(max = 10000) String content,
        MessageType messageType,
        UUID replyToMessageId
) {
}
