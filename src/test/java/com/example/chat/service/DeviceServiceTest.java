package com.example.chat.service;

import com.example.chat.dto.DeviceRegisterRequest;
import com.example.chat.dto.DeviceResponse;
import com.example.chat.model.Device;
import com.example.chat.model.User;
import com.example.chat.repository.DeviceRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DeviceServiceTest {

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private UserService userService;

    private DeviceService deviceService;

    @BeforeEach
    void setUp() {
        deviceService = new DeviceService(deviceRepository, userService);
    }

    @Test
    void registerCreatesDeviceForCurrentUser() {
        User user = user("owner");
        DeviceRegisterRequest request = request("instance-1", "token-1");
        when(userService.findByFirebaseUid(user.getFirebaseUid())).thenReturn(Optional.of(user));
        when(deviceRepository.findByAppInstanceId(request.appInstanceId())).thenReturn(Optional.empty());
        when(deviceRepository.findByFcmToken(request.fcmToken())).thenReturn(Optional.empty());
        when(deviceRepository.save(any(Device.class))).thenAnswer(invocation -> {
            Device device = invocation.getArgument(0);
            device.setId(UUID.randomUUID());
            return device;
        });

        DeviceResponse response = deviceService.register(user.getFirebaseUid(), request);

        assertThat(response.appInstanceId()).isEqualTo("instance-1");
        assertThat(response.platform()).isEqualTo("ANDROID");
        assertThat(response.enabled()).isTrue();
        verify(deviceRepository).save(any(Device.class));
    }

    @Test
    void registerUpdatesExistingAppInstanceAndTransfersOwnership() {
        User previousUser = user("previous");
        User currentUser = user("current");
        Device existing = device(previousUser, "instance-1", "old-token");
        DeviceRegisterRequest request = request("instance-1", "new-token");
        when(userService.findByFirebaseUid(currentUser.getFirebaseUid())).thenReturn(Optional.of(currentUser));
        when(deviceRepository.findByAppInstanceId(request.appInstanceId())).thenReturn(Optional.of(existing));
        when(deviceRepository.findByFcmToken(request.fcmToken())).thenReturn(Optional.empty());
        when(deviceRepository.save(existing)).thenReturn(existing);

        deviceService.register(currentUser.getFirebaseUid(), request);

        assertThat(existing.getUser()).isEqualTo(currentUser);
        assertThat(existing.getFcmToken()).isEqualTo("new-token");
        assertThat(existing.isEnabled()).isTrue();
    }

    @Test
    void registerDisablesPreviousDeviceUsingSameToken() {
        User user = user("owner");
        Device previousDevice = device(user, "old-instance", "shared-token");
        Device currentDevice = device(user, "new-instance", "old-token");
        DeviceRegisterRequest request = request("new-instance", "shared-token");
        when(userService.findByFirebaseUid(user.getFirebaseUid())).thenReturn(Optional.of(user));
        when(deviceRepository.findByAppInstanceId(request.appInstanceId())).thenReturn(Optional.of(currentDevice));
        when(deviceRepository.findByFcmToken(request.fcmToken())).thenReturn(Optional.of(previousDevice));
        when(deviceRepository.save(currentDevice)).thenReturn(currentDevice);

        deviceService.register(user.getFirebaseUid(), request);

        assertThat(previousDevice.getFcmToken()).isNull();
        assertThat(previousDevice.isEnabled()).isFalse();
        verify(deviceRepository).saveAndFlush(previousDevice);
    }

    @Test
    void registerKeepsTokenWhenItAlreadyBelongsToSameDevice() {
        User user = user("owner");
        Device device = device(user, "instance-1", "token-1");
        DeviceRegisterRequest request = request("instance-1", "token-1");
        when(userService.findByFirebaseUid(user.getFirebaseUid())).thenReturn(Optional.of(user));
        when(deviceRepository.findByAppInstanceId(request.appInstanceId())).thenReturn(Optional.of(device));
        when(deviceRepository.findByFcmToken(request.fcmToken())).thenReturn(Optional.of(device));
        when(deviceRepository.save(device)).thenReturn(device);

        deviceService.register(user.getFirebaseUid(), request);

        verify(deviceRepository, never()).saveAndFlush(any(Device.class));
    }

    @Test
    void unregisterDisablesOwnedDeviceAndClearsToken() {
        User user = user("owner");
        Device device = device(user, "instance-1", "token-1");
        when(userService.findByFirebaseUid(user.getFirebaseUid())).thenReturn(Optional.of(user));
        when(deviceRepository.findByIdAndUserId(device.getId(), user.getId())).thenReturn(Optional.of(device));

        deviceService.unregister(user.getFirebaseUid(), device.getId());

        assertThat(device.getFcmToken()).isNull();
        assertThat(device.isEnabled()).isFalse();
        assertThat(device.getLastSeenAt()).isNotNull();
        verify(deviceRepository).save(device);
    }

    @Test
    void unregisterRejectsDeviceNotOwnedByCurrentUser() {
        User user = user("owner");
        UUID deviceId = UUID.randomUUID();
        when(userService.findByFirebaseUid(user.getFirebaseUid())).thenReturn(Optional.of(user));
        when(deviceRepository.findByIdAndUserId(deviceId, user.getId())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deviceService.unregister(user.getFirebaseUid(), deviceId))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404 NOT_FOUND");

        verify(deviceRepository, never()).save(any(Device.class));
    }

    @Test
    void registerRejectsUnknownUser() {
        when(userService.findByFirebaseUid("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> deviceService.register("unknown", request("instance-1", "token-1")))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404 NOT_FOUND");

        verify(deviceRepository, never()).save(any(Device.class));
    }

    private DeviceRegisterRequest request(String appInstanceId, String token) {
        return new DeviceRegisterRequest(appInstanceId, "Pixel 9", "android", token);
    }

    private User user(String name) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFirebaseUid(name + "-firebase-uid");
        user.setUsername(name);
        user.setEmail(name + "@example.com");
        return user;
    }

    private Device device(User user, String appInstanceId, String token) {
        Device device = new Device();
        device.setId(UUID.randomUUID());
        device.setUser(user);
        device.setDeviceId(appInstanceId);
        device.setAppInstanceId(appInstanceId);
        device.setPlatform("ANDROID");
        device.setFcmToken(token);
        device.setEnabled(true);
        return device;
    }
}
