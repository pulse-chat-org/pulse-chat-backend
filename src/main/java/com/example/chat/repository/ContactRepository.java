package com.example.chat.repository;

import com.example.chat.model.Contact;
import com.example.chat.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContactRepository extends JpaRepository<Contact, UUID> {

    List<Contact> findByOwnerOrContactUserOrderByCreatedAtDesc(User owner, User contactUser);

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
}
