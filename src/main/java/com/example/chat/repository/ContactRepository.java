package com.example.chat.repository;

import com.example.chat.model.Contact;
import com.example.chat.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import java.time.LocalDateTime;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContactRepository extends JpaRepository<Contact, UUID> {

    @EntityGraph(attributePaths = {"owner", "contactUser"})
    @Query("""
            SELECT contact FROM Contact contact
            WHERE (contact.owner = :user OR contact.contactUser = :user)
              AND (contact.createdAt > :cursorCreatedAt
                   OR (contact.createdAt = :cursorCreatedAt AND contact.id > :cursorId))
            ORDER BY contact.createdAt ASC, contact.id ASC
            """)
    Slice<Contact> findAccessiblePreviousPage(
            @Param("user") User user,
            @Param("cursorId") UUID cursorId,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            Pageable pageable
    );

    @EntityGraph(attributePaths = {"owner", "contactUser"})
    @Query("""
            SELECT contact FROM Contact contact
            WHERE (contact.owner = :user OR contact.contactUser = :user)
              AND (:cursorId IS NULL OR contact.createdAt < :cursorCreatedAt
                   OR (contact.createdAt = :cursorCreatedAt AND contact.id < :cursorId))
            ORDER BY contact.createdAt DESC, contact.id DESC
            """)
    Slice<Contact> findAccessiblePage(
            @Param("user") User user,
            @Param("cursorId") UUID cursorId,
            @Param("cursorCreatedAt") LocalDateTime cursorCreatedAt,
            Pageable pageable
    );

    @Query("""
            SELECT contact
            FROM Contact contact
            WHERE contact.id = :contactId
              AND (contact.owner = :user OR contact.contactUser = :user)
            """)
    Optional<Contact> findAccessibleById(
            @Param("contactId") UUID contactId,
            @Param("user") User user
    );

    Optional<Contact> findByDirectKey(String directKey);

    @Query("""
            SELECT contact
            FROM Contact contact
            JOIN FETCH contact.owner
            JOIN FETCH contact.contactUser
            WHERE (contact.owner.id = :currentUserId AND contact.contactUser.id = :targetUserId)
               OR (contact.owner.id = :targetUserId AND contact.contactUser.id = :currentUserId)
            """)
    Optional<Contact> findRelationship(
            @Param("currentUserId") UUID currentUserId,
            @Param("targetUserId") UUID targetUserId
    );

    @Query("""
            SELECT contact
            FROM Contact contact
            JOIN FETCH contact.owner owner
            JOIN FETCH contact.contactUser contactUser
            WHERE (
                contact.owner = :user
                AND (
                    LOWER(contactUser.username) LIKE :query
                    OR LOWER(COALESCE(contactUser.firstName, '') || ' ' || COALESCE(contactUser.lastName, '')) LIKE :query
                    OR LOWER(COALESCE(contact.alias, '')) LIKE :query
                )
            ) OR (
                contact.contactUser = :user
                AND (
                    LOWER(owner.username) LIKE :query
                    OR LOWER(COALESCE(owner.firstName, '') || ' ' || COALESCE(owner.lastName, '')) LIKE :query
                    OR LOWER(COALESCE(contact.alias, '')) LIKE :query
                )
            )
            ORDER BY contact.createdAt DESC, contact.id DESC
            """)
    Slice<Contact> searchAccessibleContacts(
            @Param("user") User user,
            @Param("query") String query,
            Pageable pageable
    );
}
