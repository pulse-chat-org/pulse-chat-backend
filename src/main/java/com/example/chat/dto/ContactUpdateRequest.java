package com.example.chat.dto;

import jakarta.validation.constraints.Size;

public record ContactUpdateRequest(@Size(max = 100) String alias) {
}
