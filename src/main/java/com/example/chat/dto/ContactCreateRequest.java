package com.example.chat.dto;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record ContactCreateRequest(
        @NotEmpty List<String> userIds
) {
}
