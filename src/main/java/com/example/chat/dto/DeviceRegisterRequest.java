package com.example.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DeviceRegisterRequest(
        @NotBlank @Size(max = 255) String appInstanceId,
        @Size(max = 100) String deviceName,
        @NotBlank @Pattern(regexp = "(?i)ANDROID|IOS") String platform,
        @NotBlank @Size(max = 512) String fcmToken
) {
}
