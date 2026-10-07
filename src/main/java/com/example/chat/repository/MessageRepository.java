package com.example.chat.repository;

import com.example.chat.model.Message;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.List;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {

    @EntityGraph(attributePaths = {"sender", "replyToMessage"})
    Slice<Message> findByConversationIdOrderByCreatedAtDescIdDesc(UUID conversationId, Pageable pageable);

    Optional<Message> findBySenderIdAndClientMessageId(UUID senderId, String clientMessageId);

    @Query("""
            SELECT message
            FROM Message message
            WHERE message.conversation.id = :conversationId
              AND (
                    message.createdAt < :cursorCreatedAt
                    OR (message.createdAt = :cursorCreatedAt AND message.id < :cursorId)
              )
            ORDER BY message.createdAt DESC, message.id DESC
            """)
    @EntityGraph(attributePaths = {"sender", "replyToMessage"})
    Slice<Message> findPageBeforeCursor(
            @Param("conversationId") UUID conversationId,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") UUID cursorId,
            Pageable pageable
    );

    long countByConversationIdAndCreatedAtAfter(UUID conversationId, LocalDateTime createdAt);

    @EntityGraph(attributePaths = {"sender", "replyToMessage"})
    @Query("""
            SELECT message FROM Message message
            WHERE message.conversation.id = :conversationId
              AND (message.createdAt > :cursorCreatedAt
                   OR (message.createdAt = :cursorCreatedAt AND message.id > :cursorId))
            ORDER BY message.createdAt ASC, message.id ASC
            """)
    Slice<Message> findPageAfterCursor(
            @Param("conversationId") UUID conversationId,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            @Param("cursorId") UUID cursorId,
            Pageable pageable
    );

    long countByConversationId(UUID conversationId);

}
