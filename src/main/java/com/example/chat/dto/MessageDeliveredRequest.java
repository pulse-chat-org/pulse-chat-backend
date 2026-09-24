package com.example.chat.dto;

import jakarta.validation.constraints.Min;

public record MessageDeliveredRequest(
        @Min(1) int version
) {
}