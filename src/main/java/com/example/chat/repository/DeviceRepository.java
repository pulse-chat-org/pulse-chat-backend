package com.example.chat.repository;

import com.example.chat.model.Device;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeviceRepository extends JpaRepository<Device, UUID> {

    List<Device> findByUserId(UUID userId);

    List<Device> findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(UUID userId);

    Optional<Device> findByIdAndUserId(UUID id, UUID userId);

    Optional<Device> findByDeviceId(String deviceId);

    Optional<Device> findByAppInstanceId(String appInstanceId);

    Optional<Device> findByFcmToken(String fcmToken);
}
