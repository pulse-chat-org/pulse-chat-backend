package com.example.chat.dto;

import com.example.chat.model.User;

import java.time.LocalDateTime;
import java.util.UUID;

public record UserProfileResponse(
        UUID id,
        String username,
        String email,
        String firstName,
        String lastName,
        String phoneNumber,
        String avatarUrl,
        LocalDateTime createdAt
) {
    public static UserProfileResponse from(
            User user,
            String avatarUrl
    ) {
        return new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getPhoneNumber(),
                avatarUrl,
                user.getCreatedAt()
        );
    }
}