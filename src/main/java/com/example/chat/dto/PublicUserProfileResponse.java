package com.example.chat.dto;

import com.example.chat.model.User;

import java.util.UUID;
import java.time.LocalDateTime;

public record PublicUserProfileResponse(
        UUID id,
        String username,
        String firstName,
        String lastName,
        String avatarUrl,
        boolean online,
        LocalDateTime lastSeenAt
) {
    public static PublicUserProfileResponse from(
            User user,
            String avatarUrl
    ) {
        return new PublicUserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getFirstName(),
                user.getLastName(),
                avatarUrl,
                false,
                null
        );
    }

    public PublicUserProfileResponse withPresence(
            boolean isOnline,
            LocalDateTime latestSeenAt
    ) {
        return new PublicUserProfileResponse(
                id,
                username,
                firstName,
                lastName,
                avatarUrl,
                isOnline,
                latestSeenAt
        );
    }
}
