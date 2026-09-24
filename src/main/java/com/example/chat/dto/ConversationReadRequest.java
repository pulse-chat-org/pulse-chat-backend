package com.example.chat.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ConversationReadRequest(
        @NotNull UUID messageId,
        @Min(1) int version
) {
}