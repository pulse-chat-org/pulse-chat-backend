package com.example.chat.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record ContactRecommendationResponse(
        UUID userId,
        String username,
        String firstName,
        String lastName,
        String avatarUrl,
        boolean online,
        LocalDateTime lastSeenAt
) {
}
