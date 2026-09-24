package com.example.chat.dto;

import com.example.chat.model.User;

import java.util.UUID;

public record PublicUserProfileResponse(
        UUID id,
        String username,
        String firstName,
        String lastName,
        String avatarUrl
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
                avatarUrl
        );
    }
}