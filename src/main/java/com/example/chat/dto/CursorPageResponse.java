package com.example.chat.dto;

import java.util.List;
import java.util.UUID;

public record CursorPageResponse<T>(List<T> items, UUID nextCursor, boolean hasMore,
                                    UUID previousCursor, boolean hasPrevious) {
}
