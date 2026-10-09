package com.example.chat.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;

import com.example.chat.dto.UserProfileUpdateRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.dto.UserProfileResponse;
import com.example.chat.dto.PublicUserProfileResponse;
import com.example.chat.model.User;
import com.example.chat.repository.UserRepository;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final S3StorageService s3StorageService;
    private final TransactionTemplate transactionTemplate;
    @PersistenceContext
    private EntityManager entityManager;

    public UserService(UserRepository userRepository,
                       S3StorageService s3StorageService,
                       PlatformTransactionManager transactionManager) {
        this.userRepository = userRepository;
        this.s3StorageService = s3StorageService;
        this.transactionTemplate = new TransactionTemplate(
                transactionManager
        );
    }

    @Transactional
    public User createIfNotExists(String firebaseUid, String email, String username, String firstName, String lastName) {
        Optional<User> existing = userRepository.findByFirebaseUid(firebaseUid);
        if (existing.isPresent()) {
            return existing.get();
        }

        User u = new User();
        u.setFirebaseUid(firebaseUid);
        u.setEmail(email);
        u.setUsername(username);
        u.setFirstName(firstName);
        u.setLastName(lastName);
        User saved = userRepository.save(u);
        return saved;
    }

    public UserProfileResponse updateProfile(
            String firebaseUid,
            UserProfileUpdateRequest request
    ) {
        User currentUser = requireUserByFirebaseUid(firebaseUid);
        String previousAvatarKey;
        String uploadedAvatarKey = uploadAvatarIfPresent(
                currentUser.getId(),
                request
        );

        try {
            String finalUploadedAvatarKey = uploadedAvatarKey;

            previousAvatarKey = transactionTemplate.execute(status -> {
                User user = userRepository.findByFirebaseUidForUpdate(firebaseUid)
                        .orElseThrow(() -> new ResponseStatusException(
                                HttpStatus.NOT_FOUND, ErrorMessageConstants.USER_NOT_FOUND));
                // The initial lookup may still be cached while another upload has committed.
                entityManager.refresh(user);
                String oldAvatarKey = user.getAvatarObjectKey();

                applyProfileChanges(user, request);

                if (finalUploadedAvatarKey != null) {
                    s3StorageService.activateAvatar(finalUploadedAvatarKey);
                    user.setAvatarObjectKey(finalUploadedAvatarKey);
                }

                userRepository.saveAndFlush(user);
                if (finalUploadedAvatarKey != null) {
                    s3StorageService.retireAvatar(oldAvatarKey);
                }
                return oldAvatarKey;
            });
        } catch (RuntimeException exception) {
            deleteQuietly(uploadedAvatarKey);
            throw exception;
        }

        if (uploadedAvatarKey != null) {
            deleteQuietly(previousAvatarKey);
        }

        return getProfile(firebaseUid);
    }

    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmail(email);
    }

    public Optional<User> findByUsername(String username) {
        return userRepository.findByUsername(username);
    }

    public Optional<User> findById(UUID id) {
        return userRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public List<User> findFriendRecommendations(User currentUser, Pageable pageable) {
        return userRepository.findFriendRecommendations(currentUser, pageable);
    }

    public Optional<User> findByFirebaseUid(String firebaseUid) {
        return userRepository.findByFirebaseUid(firebaseUid);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(String firebaseUid) {
        User user = requireUserByFirebaseUid(firebaseUid);

        return UserProfileResponse.from(
                user,
                createAvatarUrl(user)
        );
    }

    @Transactional(readOnly = true)
    public PublicUserProfileResponse getPublicProfile(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.USER_NOT_FOUND
                ));

        return PublicUserProfileResponse.from(
                user,
                createAvatarUrl(user)
        );
    }

    private User requireUserByFirebaseUid(String firebaseUid) {
        return userRepository.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.USER_NOT_FOUND
                ));
    }

    private String uploadAvatarIfPresent(
            UUID userId,
            UserProfileUpdateRequest request
    ) {
        if (request.avatar() == null) {
            return null;
        }

        return s3StorageService.uploadUserAvatar(
                userId,
                request.avatar()
        );
    }

    private void applyProfileChanges(
            User user,
            UserProfileUpdateRequest request
    ) {
        if (request.firstName() != null) {
            user.setFirstName(request.firstName().trim());
        }

        if (request.lastName() != null) {
            user.setLastName(request.lastName().trim());
        }

        if (request.phoneNumber() != null) {
            user.setPhoneNumber(request.phoneNumber().trim());
        }
    }

    String createAvatarUrl(User user) {
        return s3StorageService.createDownloadUrl(
                user.getAvatarObjectKey()
        );
    }

    private void deleteQuietly(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }

        try {
            s3StorageService.delete(objectKey);
        } catch (RuntimeException ignored) {
            // Profile update remains successful if old-file cleanup fails.
        }
    }
}
