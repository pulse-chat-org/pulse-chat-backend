package com.example.chat.repository;

import com.example.chat.model.NotificationOutbox;
import com.example.chat.model.NotificationOutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, UUID> {

    List<NotificationOutbox> findByStatusInAndAvailableAtLessThanEqualOrderByCreatedAt(
            List<NotificationOutboxStatus> statuses,
            LocalDateTime availableAt
    );
}
