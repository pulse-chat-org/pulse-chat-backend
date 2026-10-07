package com.example.chat.repository;

import com.example.chat.model.Device;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceRepository extends JpaRepository<Device, UUID> {

    List<Device> findByUserId(UUID userId);

    List<Device> findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(UUID userId);

    Optional<Device> findByIdAndUserId(UUID id, UUID userId);

    Optional<Device> findByDeviceId(String deviceId);

    Optional<Device> findByAppInstanceId(String appInstanceId);

    Optional<Device> findByAppInstanceIdAndUserId(String appInstanceId, UUID userId);

    Optional<Device> findByFcmToken(String fcmToken);

    @Query("""
            SELECT device.user.id AS userId, MAX(device.lastSeenAt) AS lastSeenAt
            FROM Device device
            WHERE device.user.id IN :userIds
              AND device.enabled = true
            GROUP BY device.user.id
            """)
    List<UserPresenceProjection> findLatestPresenceByUserIds(
            @Param("userIds") List<UUID> userIds
    );
}
