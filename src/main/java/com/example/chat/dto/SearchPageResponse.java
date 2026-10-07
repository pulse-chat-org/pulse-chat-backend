package com.example.chat.dto;

import java.util.List;

public record SearchPageResponse<T>(
        List<T> items,
        Integer nextPage,
        boolean hasMore
) {
}
