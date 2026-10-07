package com.example.chat.repository;

import java.time.LocalDateTime;
import java.util.UUID;

public interface UserPresenceProjection {

    UUID getUserId();

    LocalDateTime getLastSeenAt();
}
