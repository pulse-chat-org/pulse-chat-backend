package com.example.chat.repository;

import com.example.chat.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByFirebaseUid(String firebaseUid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT user FROM User user WHERE user.firebaseUid = :firebaseUid")
    Optional<User> findByFirebaseUidForUpdate(@Param("firebaseUid") String firebaseUid);

    Optional<User> findByUsername(String username);

    Optional<User> findByEmail(String email);

    Optional<User> findById(UUID id);

    @Query("SELECT user.firebaseUid FROM User user WHERE user.id = :id")
    Optional<String> findFirebaseUidById(@Param("id") UUID id);

    @Query("""
            SELECT user
            FROM User user
            WHERE user <> :currentUser
              AND NOT EXISTS (
                  SELECT contact.id
                  FROM Contact contact
                  WHERE (contact.owner = :currentUser AND contact.contactUser = user)
                     OR (contact.owner = user AND contact.contactUser = :currentUser)
              )
            ORDER BY user.createdAt DESC
            """)
    List<User> findFriendRecommendations(
            @Param("currentUser") User currentUser,
            Pageable pageable
    );
}
