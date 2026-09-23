package com.example.chat.repository;

import com.example.chat.model.NotificationOutbox;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface NotificationOutboxRepository extends JpaRepository<NotificationOutbox, UUID> {

    @Query(value = """
            SELECT *
            FROM notification_outbox
            WHERE status IN ('PENDING', 'RETRY', 'PROCESSING')
              AND available_at <= :now
            ORDER BY created_at
            FOR UPDATE SKIP LOCKED
            LIMIT :batchSize
            """, nativeQuery = true)
    List<NotificationOutbox> lockDispatchableBatch(
            @Param("now") LocalDateTime now,
            @Param("batchSize") int batchSize
    );
}
