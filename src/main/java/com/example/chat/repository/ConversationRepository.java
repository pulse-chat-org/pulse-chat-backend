package com.example.chat.repository;

import com.example.chat.model.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import java.time.LocalDateTime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    @Query("""
            SELECT conversation FROM Conversation conversation
            JOIN ConversationParticipant participant ON participant.conversation = conversation
            LEFT JOIN FETCH conversation.lastMessage lastMessage
            LEFT JOIN FETCH lastMessage.sender
            LEFT JOIN FETCH lastMessage.replyToMessage
            WHERE participant.user.id = :userId AND participant.leftAt IS NULL
              AND ((CAST(:cursorLastMessageAt AS LocalDateTime) IS NULL AND conversation.lastMessageAt IS NOT NULL)
                   OR conversation.lastMessageAt > :cursorLastMessageAt
                   OR (((CAST(:cursorLastMessageAt AS LocalDateTime) IS NULL AND conversation.lastMessageAt IS NULL)
                        OR conversation.lastMessageAt = :cursorLastMessageAt)
                       AND (conversation.createdAt > :cursorCreatedAt
                            OR (conversation.createdAt = :cursorCreatedAt AND conversation.id > :cursorId))))
            ORDER BY conversation.lastMessageAt ASC NULLS FIRST, conversation.createdAt ASC, conversation.id ASC
            """)
    Slice<Conversation> findActivePreviousPage(
            @Param("userId") UUID userId,
            @Param("cursorId") UUID cursorId,
            @Param("cursorLastMessageAt") LocalDateTime cursorLastMessageAt,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            Pageable pageable
    );

    Optional<Conversation> findByDirectKey(String directKey);

    @Query("""
            SELECT conversation FROM Conversation conversation
            JOIN ConversationParticipant participant ON participant.conversation = conversation
            LEFT JOIN FETCH conversation.lastMessage lastMessage
            LEFT JOIN FETCH lastMessage.sender
            LEFT JOIN FETCH lastMessage.replyToMessage
            WHERE participant.user.id = :userId AND participant.leftAt IS NULL
              AND (:cursorId IS NULL
                   OR (CAST(:cursorLastMessageAt AS LocalDateTime) IS NOT NULL AND
                       (conversation.lastMessageAt < :cursorLastMessageAt OR conversation.lastMessageAt IS NULL))
                   OR (((CAST(:cursorLastMessageAt AS LocalDateTime) IS NULL AND conversation.lastMessageAt IS NULL)
                        OR conversation.lastMessageAt = :cursorLastMessageAt)
                       AND (conversation.createdAt < :cursorCreatedAt
                            OR (conversation.createdAt = :cursorCreatedAt AND conversation.id < :cursorId))))
            ORDER BY conversation.lastMessageAt DESC NULLS LAST, conversation.createdAt DESC, conversation.id DESC
            """)
    Slice<Conversation> findActivePage(
            @Param("userId") UUID userId,
            @Param("cursorId") UUID cursorId,
            @Param("cursorLastMessageAt") LocalDateTime cursorLastMessageAt,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            Pageable pageable
    );

    @Query("""
            SELECT DISTINCT conversation
            FROM Conversation conversation
            JOIN ConversationParticipant currentParticipant
              ON currentParticipant.conversation = conversation
            JOIN ConversationParticipant otherParticipant
              ON otherParticipant.conversation = conversation
            JOIN otherParticipant.user otherUser
            LEFT JOIN FETCH conversation.lastMessage lastMessage
            LEFT JOIN FETCH lastMessage.sender
            LEFT JOIN FETCH lastMessage.replyToMessage
            WHERE currentParticipant.user.id = :userId
              AND currentParticipant.leftAt IS NULL
              AND otherParticipant.user.id <> :userId
              AND otherParticipant.leftAt IS NULL
              AND (
                  LOWER(otherUser.username) LIKE :query
                  OR LOWER(COALESCE(otherUser.firstName, '') || ' ' || COALESCE(otherUser.lastName, '')) LIKE :query
              )
            ORDER BY conversation.lastMessageAt DESC NULLS LAST, conversation.createdAt DESC, conversation.id DESC
            """)
    Slice<Conversation> searchActiveByUserId(
            @Param("userId") UUID userId,
            @Param("query") String query,
            Pageable pageable
    );
}
