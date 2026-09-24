package com.example.chat.service;
import org.springframework.transaction.PlatformTransactionManager;

import com.example.chat.dto.UserProfileResponse;
import com.example.chat.dto.PublicUserProfileResponse;
import com.example.chat.model.User;
import com.example.chat.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    private static final String FIREBASE_UID = "firebase-user-id";

    @Mock
    private UserRepository userRepository;

    @Mock
    private S3StorageService s3StorageService;

    @Mock
    private PlatformTransactionManager transactionManager;

    private UserService userService;

    @BeforeEach
    void setUp() {
        userService = new UserService(
                userRepository,
                s3StorageService,
                transactionManager
        );
    }

    @Test
    void getProfileReturnsCurrentUser() {
        s3StorageService.createDownloadUrl(null);
        UUID userId = UUID.randomUUID();
        LocalDateTime createdAt = LocalDateTime.now();
        User user = new User();
        user.setId(userId);
        user.setUsername("pulse-user");
        user.setEmail("pulse@example.com");
        user.setFirstName("Pulse");
        user.setLastName("User");
        user.setPhoneNumber("0123456789");
        user.setCreatedAt(createdAt);
        when(userRepository.findByFirebaseUid(FIREBASE_UID))
                .thenReturn(Optional.of(user));

        UserProfileResponse response = userService.getProfile(FIREBASE_UID);

        assertEquals(userId, response.id());
        assertEquals("pulse-user", response.username());
        assertEquals("pulse@example.com", response.email());
        assertEquals("Pulse", response.firstName());
        assertEquals("User", response.lastName());
        assertEquals("0123456789", response.phoneNumber());
        assertEquals(createdAt, response.createdAt());
    }

    @Test
    void getProfileRejectsUnknownUser() {
        s3StorageService.createDownloadUrl(null);
        when(userRepository.findByFirebaseUid(FIREBASE_UID))
                .thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> userService.getProfile(FIREBASE_UID)
        );

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void getPublicProfileReturnsOnlyPublicUserFields() {
        s3StorageService.createDownloadUrl(null);
        UUID userId = UUID.randomUUID();
        User user = new User();
        user.setId(userId);
        user.setFirebaseUid(FIREBASE_UID);
        user.setUsername("public-user");
        user.setEmail("private@example.com");
        user.setFirstName("Public");
        user.setLastName("User");
        user.setPhoneNumber("0123456789");
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        PublicUserProfileResponse response = userService.getPublicProfile(userId);

        assertEquals(userId, response.id());
        assertEquals("public-user", response.username());
        assertEquals("Public", response.firstName());
        assertEquals("User", response.lastName());
    }

    @Test
    void getPublicProfileRejectsUnknownUser() {
        s3StorageService.createDownloadUrl(null);
        UUID userId = UUID.randomUUID();
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        ResponseStatusException error = assertThrows(
                ResponseStatusException.class,
                () -> userService.getPublicProfile(userId)
        );

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }
}
