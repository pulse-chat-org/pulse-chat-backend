package com.example.chat.repository;

import com.example.chat.model.ConversationParticipant;
import com.example.chat.model.ConversationParticipantId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationParticipantRepository
        extends JpaRepository<ConversationParticipant, ConversationParticipantId> {

    List<ConversationParticipant> findByUserId(UUID userId);

    List<ConversationParticipant> findByConversationId(UUID conversationId);

    @Query("""
            SELECT participant
            FROM ConversationParticipant participant
            JOIN FETCH participant.user
            WHERE participant.conversation.id IN :conversationIds
              AND participant.leftAt IS NULL
            """)
    List<ConversationParticipant> findActiveByConversationIds(
            @Param("conversationIds") Collection<UUID> conversationIds
    );

    @Query("""
            SELECT participant.conversation.id AS conversationId,
                   COUNT(message.id) AS unreadCount
            FROM ConversationParticipant participant
            LEFT JOIN Message message
              ON message.conversation = participant.conversation
             AND (
                    participant.lastReadAt IS NULL
                    OR message.createdAt > participant.lastReadAt
                 )
            WHERE participant.user.id = :userId
              AND participant.leftAt IS NULL
              AND participant.conversation.id IN :conversationIds
            GROUP BY participant.conversation.id
            """)
    List<ConversationUnreadCount> findUnreadCounts(
            @Param("userId") UUID userId,
            @Param("conversationIds") Collection<UUID> conversationIds
    );

    Optional<ConversationParticipant> findByConversationIdAndUserId(UUID conversationId, UUID userId);

    interface ConversationUnreadCount {
        UUID getConversationId();

        long getUnreadCount();
    }
}
