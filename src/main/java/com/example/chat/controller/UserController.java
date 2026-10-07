package com.example.chat.controller;

import com.example.chat.constants.FirebaseConstants;
import com.example.chat.dto.UserProfileResponse;
import com.example.chat.dto.UserProfileUpdateRequest;
import com.example.chat.dto.PublicUserProfileResponse;
import com.example.chat.dto.UserPresenceResponse;
import com.example.chat.constants.PresenceConstants;
import com.example.chat.service.UserService;
import com.example.chat.service.DeviceService;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.validation.annotation.Validated;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;
import java.util.List;

@RestController
@Validated
@RequestMapping("/api/users")
public class UserController {

    private final UserService userService;
    private final DeviceService deviceService;

    public UserController(UserService userService, DeviceService deviceService) {
        this.userService = userService;
        this.deviceService = deviceService;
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
        PublicUserProfileResponse profile = userService.getPublicProfile(userId);
        DeviceService.Presence presence = deviceService.getPresence(List.of(userId)).get(userId);
        return ResponseEntity.ok(profile.withPresence(
                presence != null && presence.online(),
                presence == null ? null : presence.lastSeenAt()
        ));
    }

    @GetMapping("/presence")
    public ResponseEntity<List<UserPresenceResponse>> getPresence(
            @RequestParam @Size(min = 1, max = PresenceConstants.MAX_QUERY_USER_COUNT)
            List<@NotNull UUID> userIds
    ) {
        List<UUID> uniqueUserIds = userIds.stream().distinct().toList();
        var presenceByUserId = deviceService.getPresence(uniqueUserIds);
        return ResponseEntity.ok(uniqueUserIds.stream().map(userId -> {
            DeviceService.Presence presence = presenceByUserId.get(userId);
            return new UserPresenceResponse(userId, presence != null && presence.online(),
                    presence == null ? null : presence.lastSeenAt());
        }).toList());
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
