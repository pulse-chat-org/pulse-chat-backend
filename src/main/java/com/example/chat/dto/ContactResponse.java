package com.example.chat.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record ContactResponse(
        UUID id,
        UUID contactUserId,
        String username,
        String email,
        String firstName,
        String lastName,
        String avatarUrl,
        String alias,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
