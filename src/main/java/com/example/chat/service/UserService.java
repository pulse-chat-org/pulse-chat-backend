package com.example.chat.service;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.chat.model.User;
import com.example.chat.repository.UserRepository;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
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

    @Transactional
    public User updateProfile(String firebaseUid, String firstName, String lastName) {
        Optional<User> existing = userRepository.findByFirebaseUid(firebaseUid);
        if (existing.isPresent()) {
            User u = existing.get();
            u.setFirstName(firstName);
            u.setLastName(lastName);
            return userRepository.save(u);
        }
        return null;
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

    public Optional<User> findByFirebaseUid(String firebaseUid) {
        return userRepository.findByFirebaseUid(firebaseUid);
    }
}
