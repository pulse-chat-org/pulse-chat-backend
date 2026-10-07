package com.example.chat.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record UserPresenceResponse(UUID userId, boolean online, LocalDateTime lastSeenAt) {
}
