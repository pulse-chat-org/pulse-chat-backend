package com.example.chat.controller;

import com.example.chat.constants.FirebaseConstants;
import com.example.chat.dto.UserProfileResponse;
import com.example.chat.dto.UserProfileUpdateRequest;
import com.example.chat.dto.PublicUserProfileResponse;
import com.example.chat.service.UserService;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.UUID;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> getCurrentUserProfile(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid
    ) {
        return ResponseEntity.ok(userService.getProfile(firebaseUid));
    }

    @GetMapping("/{userId}")
    public ResponseEntity<PublicUserProfileResponse> getPublicUserProfile(
            @PathVariable UUID userId
    ) {
        return ResponseEntity.ok(userService.getPublicProfile(userId));
    }

    @PatchMapping(
            value = "/me",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE
    )
    public ResponseEntity<UserProfileResponse> updateCurrentUserProfile(
            @RequestAttribute(
                    FirebaseConstants.UID_REQUEST_ATTRIBUTE
            )
            String firebaseUid,
            @Valid
            @ModelAttribute
            UserProfileUpdateRequest request
    ) {
        return ResponseEntity.ok(
                userService.updateProfile(firebaseUid, request)
        );
    }
}
