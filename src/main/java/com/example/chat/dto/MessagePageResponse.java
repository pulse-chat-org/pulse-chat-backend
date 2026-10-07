package com.example.chat.dto;

import java.util.List;
import java.util.UUID;

public record MessagePageResponse(
        List<MessageResponse> items,
        UUID nextCursor,
        boolean hasMore,
        UUID previousCursor,
        boolean hasNewer
) {
}
