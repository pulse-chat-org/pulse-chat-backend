package com.example.chat.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record DeviceResponse(
        UUID id,
        String appInstanceId,
        String deviceName,
        String platform,
        boolean enabled,
        LocalDateTime tokenUpdatedAt,
        LocalDateTime lastSeenAt,
        LocalDateTime createdAt
) {
}
