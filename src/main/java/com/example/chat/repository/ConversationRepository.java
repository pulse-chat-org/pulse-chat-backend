package com.example.chat.repository;

import com.example.chat.model.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Optional<Conversation> findByDirectKey(String directKey);

    @Query("""
            SELECT DISTINCT conversation
            FROM Conversation conversation
            JOIN ConversationParticipant participant
              ON participant.conversation = conversation
            LEFT JOIN FETCH conversation.lastMessage lastMessage
            LEFT JOIN FETCH lastMessage.sender
            LEFT JOIN FETCH lastMessage.replyToMessage
            WHERE participant.user.id = :userId
              AND participant.leftAt IS NULL
            ORDER BY conversation.lastMessageAt DESC NULLS LAST, conversation.createdAt DESC
            """)
    List<Conversation> findActiveByUserId(@Param("userId") UUID userId);
}
