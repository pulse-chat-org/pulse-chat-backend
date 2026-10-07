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
            SELECT candidate.*
            FROM notification_outbox candidate
            WHERE candidate.status IN ('PENDING', 'RETRY', 'PROCESSING')
              AND candidate.available_at <= :now
              AND NOT EXISTS (
                  SELECT 1 FROM notification_outbox earlier
                  WHERE earlier.recipient_id = candidate.recipient_id
                    AND earlier.status IN ('PENDING', 'RETRY', 'PROCESSING')
                    AND (earlier.created_at, earlier.id) < (candidate.created_at, candidate.id)
              )
            ORDER BY candidate.created_at, candidate.id
            FOR UPDATE OF candidate SKIP LOCKED
            LIMIT :batchSize
            """, nativeQuery = true)
    List<NotificationOutbox> lockDispatchableBatch(
            @Param("now") LocalDateTime now,
            @Param("batchSize") int batchSize
    );
}
