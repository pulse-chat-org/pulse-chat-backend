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

    @Query(value = """
            SELECT participant.conversation_id AS "conversationId",
                   (SELECT COUNT(*) FROM messages message
                    WHERE message.conversation_id = participant.conversation_id
                      AND message.created_at > COALESCE(participant.last_read_at, '-infinity'::timestamp)
                   ) AS "unreadCount"
            FROM conversation_participants participant
            WHERE participant.user_id = :userId
              AND participant.left_at IS NULL
              AND participant.conversation_id IN :conversationIds
            """, nativeQuery = true)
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
