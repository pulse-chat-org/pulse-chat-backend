package com.example.chat.service;

import com.example.chat.model.Device;
import com.example.chat.notification.ClaimedOutboxEvent;
import com.example.chat.notification.PushNotification;
import com.example.chat.notification.PushNotificationException;
import com.example.chat.notification.PushNotificationGateway;
import com.example.chat.repository.DeviceRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
@ConditionalOnProperty(name = "notification.outbox.enabled", havingValue = "true")
public class NotificationOutboxProcessor {

    private final OutboxClaimService claimService;
    private final DeviceRepository deviceRepository;
    private final PushNotificationGateway pushGateway;
    private final int batchSize;
    private final int leaseSeconds;
    private final int maxAttempts;
    private final int baseRetrySeconds;

    public NotificationOutboxProcessor(
            OutboxClaimService claimService,
            DeviceRepository deviceRepository,
            PushNotificationGateway pushGateway,
            @Value("${notification.outbox.batch-size:50}") int batchSize,
            @Value("${notification.outbox.lease-seconds:60}") int leaseSeconds,
            @Value("${notification.outbox.max-attempts:5}") int maxAttempts,
            @Value("${notification.outbox.base-retry-seconds:10}") int baseRetrySeconds
    ) {
        this.claimService = claimService;
        this.deviceRepository = deviceRepository;
        this.pushGateway = pushGateway;
        this.batchSize = batchSize;
        this.leaseSeconds = leaseSeconds;
        this.maxAttempts = maxAttempts;
        this.baseRetrySeconds = baseRetrySeconds;
    }

    @Scheduled(fixedDelayString = "${notification.outbox.fixed-delay-ms:1000}")
    public void processBatch() {
        claimService.claim(batchSize, leaseSeconds).forEach(this::process);
    }

    void process(ClaimedOutboxEvent event) {
        List<Device> devices = deviceRepository
                .findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(event.recipientId());
        try {
            for (Device device : devices) {
                send(event, device);
            }
            claimService.markSent(event);
        } catch (RuntimeException exception) {
            claimService.markFailed(
                    event,
                    errorMessage(exception),
                    maxAttempts,
                    baseRetrySeconds
            );
        }
    }

    private void send(ClaimedOutboxEvent event, Device device) {
        try {
            pushGateway.send(new PushNotification(device.getFcmToken(), toData(event)));
        } catch (PushNotificationException exception) {
            if (exception.isInvalidToken()) {
                device.setFcmToken(null);
                device.setEnabled(false);
                deviceRepository.save(device);
                return;
            }
            throw exception;
        }
    }

    private Map<String, String> toData(ClaimedOutboxEvent event) {
        Map<String, String> data = new LinkedHashMap<>();
        data.put("eventId", event.id().toString());
        data.put("eventType", event.eventType());
        data.put("aggregateId", event.aggregateId().toString());
        event.payload().forEach((key, value) -> {
            if (value != null) {
                data.put(key, String.valueOf(value));
            }
        });
        return Map.copyOf(data);
    }

    private String errorMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}
