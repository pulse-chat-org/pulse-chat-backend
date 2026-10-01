package com.example.chat.repository;

import com.example.chat.model.MessageReceipt;
import com.example.chat.model.MessageReceiptId;
import com.example.chat.repository.projection.PendingDeliveryFrontier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageReceiptRepository
        extends JpaRepository<MessageReceipt, MessageReceiptId> {

    Optional<MessageReceipt> findByMessageIdAndUserId(
            UUID messageId,
            UUID userId
    );

    List<MessageReceipt> findByMessageId(UUID messageId);

    List<MessageReceipt> findByMessageIdIn(Collection<UUID> messageIds);

    @Query("""
            SELECT receipt
            FROM MessageReceipt receipt
            WHERE receipt.user.id = :userId
              AND receipt.message.id IN :messageIds
            """)
    List<MessageReceipt> findByUserIdAndMessageIdIn(
            @Param("userId") UUID userId,
            @Param("messageIds") Collection<UUID> messageIds
    );

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE MessageReceipt receipt
            SET receipt.deliveredVersion = :newVersion,
                receipt.deliveredAt = COALESCE(receipt.deliveredAt, :deliveredAt),
                receipt.updatedAt = :deliveredAt
            WHERE receipt.message.id = :messageId
              AND receipt.user.id = :userId
              AND receipt.deliveredVersion < :requestedVersion
            """)
    int markDeliveredIfNeeded(
            @Param("messageId") UUID messageId,
            @Param("userId") UUID userId,
            @Param("requestedVersion") int requestedVersion,
            @Param("newVersion") int newVersion,
            @Param("deliveredAt") LocalDateTime deliveredAt
    );

    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE MessageReceipt receipt
            SET receipt.deliveredVersion = CASE
                    WHEN receipt.deliveredVersion >= :previousVersion THEN :newVersion
                    ELSE receipt.deliveredVersion
                END,
                receipt.readVersion = CASE
                    WHEN receipt.readVersion >= :previousVersion THEN :newVersion
                    ELSE receipt.readVersion
                END,
                receipt.updatedAt = :updatedAt
            WHERE receipt.message.id = :messageId
            """)
    int carryForwardTransferStatus(
            @Param("messageId") UUID messageId,
            @Param("previousVersion") int previousVersion,
            @Param("newVersion") int newVersion,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    @Modifying
    @Query("""
            UPDATE MessageReceipt receipt
            SET receipt.readVersion = receipt.message.version,
                receipt.deliveredVersion = receipt.message.version,
                receipt.readAt = :readAt,
                receipt.deliveredAt = COALESCE(receipt.deliveredAt, :readAt),
                receipt.updatedAt = :readAt
            WHERE receipt.user.id = :userId
              AND receipt.message.conversation.id = :conversationId
              AND receipt.readVersion < receipt.message.version
              AND (
                    receipt.message.createdAt < :targetCreatedAt
                    OR (
                        receipt.message.createdAt = :targetCreatedAt
                        AND receipt.message.id <= :targetMessageId
                    )
              )
            """)
    int markQueueReadThrough(
            @Param("userId") UUID userId,
            @Param("conversationId") UUID conversationId,
            @Param("targetCreatedAt") LocalDateTime targetCreatedAt,
            @Param("targetMessageId") UUID targetMessageId,
            @Param("readAt") LocalDateTime readAt
    );

    @Modifying
    @Query("""
        UPDATE MessageReceipt receipt
        SET receipt.deliveredVersion = receipt.message.version,
            receipt.deliveredAt = COALESCE(receipt.deliveredAt, :deliveredAt),
            receipt.updatedAt = :deliveredAt
        WHERE receipt.user.id = :userId
          AND receipt.message.conversation.id = :conversationId
          AND receipt.deliveredVersion < receipt.message.version
          AND (
                receipt.message.createdAt < :targetCreatedAt
                OR (
                    receipt.message.createdAt = :targetCreatedAt
                    AND receipt.message.id <= :targetMessageId
                )
          )
        """)
    int markQueueDeliveredThrough(
            @Param("userId") UUID userId,
            @Param("conversationId") UUID conversationId,
            @Param("targetCreatedAt") LocalDateTime targetCreatedAt,
            @Param("targetMessageId") UUID targetMessageId,
            @Param("deliveredAt") LocalDateTime deliveredAt
    );

    @Query(value = """
        SELECT DISTINCT ON (message.conversation_id)
               message.id AS "messageId",
               message.conversation_id AS "conversationId",
               message.created_at AS "createdAt"
        FROM message_receipts receipt
        JOIN messages message
          ON message.id = receipt.message_id
        WHERE receipt.user_id = :userId
          AND receipt.delivered_version < message.version
        ORDER BY message.conversation_id,
                 message.created_at DESC,
                 message.id DESC
        """, nativeQuery = true)
    List<PendingDeliveryFrontier> findPendingDeliveryFrontiers(
            @Param("userId") UUID userId
    );
}
