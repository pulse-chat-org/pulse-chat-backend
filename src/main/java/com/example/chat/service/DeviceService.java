package com.example.chat.service;

import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.dto.DeviceRegisterRequest;
import com.example.chat.dto.DeviceResponse;
import com.example.chat.model.Device;
import com.example.chat.model.User;
import com.example.chat.repository.DeviceRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.UUID;
import com.example.chat.constants.PresenceConstants;
import com.example.chat.repository.UserPresenceProjection;

@Service
public class DeviceService {

    private final DeviceRepository deviceRepository;
    private final UserService userService;

    public DeviceService(DeviceRepository deviceRepository, UserService userService) {
        this.deviceRepository = deviceRepository;
        this.userService = userService;
    }

    @Transactional
    public DeviceResponse register(String firebaseUid, DeviceRegisterRequest request) {
        User currentUser = requireUser(firebaseUid);
        Device device = deviceRepository.findByAppInstanceId(request.appInstanceId())
                .orElseGet(Device::new);

        deviceRepository.findByFcmToken(request.fcmToken())
                .filter(existing -> !existing.getId().equals(device.getId()))
                .ifPresent(existing -> {
                    existing.setFcmToken(null);
                    existing.setEnabled(false);
                    deviceRepository.saveAndFlush(existing);
                });

        LocalDateTime now = LocalDateTime.now();
        device.setUser(currentUser);
        device.setDeviceId(request.appInstanceId());
        device.setAppInstanceId(request.appInstanceId());
        device.setDeviceName(normalizeOptional(request.deviceName()));
        device.setPlatform(request.platform().toUpperCase(Locale.ROOT));
        device.setFcmToken(request.fcmToken());
        device.setEnabled(true);
        device.setLastLoginAt(now);
        device.setLastSeenAt(now);
        return toResponse(deviceRepository.save(device));
    }

    @Transactional
    public void unregister(String firebaseUid, UUID deviceId) {
        User currentUser = requireUser(firebaseUid);
        Device device = deviceRepository.findByIdAndUserId(deviceId, currentUser.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.DEVICE_NOT_FOUND));
        device.setFcmToken(null);
        device.setEnabled(false);
        device.setLastSeenAt(LocalDateTime.now());
        deviceRepository.save(device);
    }

    @Transactional
    public void touchPresence(String firebaseUid, String appInstanceId) {
        User currentUser = requireUser(firebaseUid);
        Device device = deviceRepository.findByAppInstanceIdAndUserId(appInstanceId, currentUser.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.DEVICE_NOT_FOUND));
        device.setEnabled(true);
        device.setLastSeenAt(LocalDateTime.now());
        deviceRepository.save(device);
    }

    @Transactional(readOnly = true)
    public Map<UUID, Presence> getPresence(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }

        LocalDateTime onlineThreshold = LocalDateTime.now()
                .minusSeconds(PresenceConstants.ONLINE_WINDOW_SECONDS);
        return deviceRepository.findLatestPresenceByUserIds(List.copyOf(userIds))
                .stream()
                .collect(Collectors.toMap(
                        UserPresenceProjection::getUserId,
                        projection -> new Presence(
                                projection.getLastSeenAt() != null
                                        && !projection.getLastSeenAt().isBefore(onlineThreshold),
                                projection.getLastSeenAt()
                        )
                ));
    }

    public record Presence(boolean online, LocalDateTime lastSeenAt) {
    }

    private User requireUser(String firebaseUid) {
        return userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.USER_NOT_FOUND));
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private DeviceResponse toResponse(Device device) {
        return new DeviceResponse(
                device.getId(),
                device.getAppInstanceId(),
                device.getDeviceName(),
                device.getPlatform(),
                device.isEnabled(),
                device.getTokenUpdatedAt(),
                device.getLastSeenAt(),
                device.getCreatedAt()
        );
    }
}
