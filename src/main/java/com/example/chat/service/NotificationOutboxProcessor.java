package com.example.chat.service;

import com.example.chat.constants.NotificationConstants;
import com.example.chat.constants.MessageConstants;
import com.example.chat.constants.OutboxConstants;
import com.example.chat.constants.PrivateAccessConstants;
import com.example.chat.model.Device;
import com.example.chat.notification.ClaimedOutboxEvent;
import com.example.chat.notification.PushNotification;
import com.example.chat.notification.PushNotificationException;
import com.example.chat.notification.PushNotificationGateway;
import com.example.chat.repository.DeviceRepository;
import com.example.chat.repository.UserRepository;
import com.example.chat.security.PrivateAccessPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Service
@ConditionalOnProperty(
        name = OutboxConstants.ENABLED_PROPERTY,
        havingValue = OutboxConstants.ENABLED_VALUE
)
public class NotificationOutboxProcessor {

    private final OutboxClaimService claimService;
    private final DeviceRepository deviceRepository;
    private final PushNotificationGateway pushGateway;
    private final UserRepository userRepository;
    private final PrivateAccessPolicy privateAccessPolicy;
    private final CloudFrontUrlService downloadUrls;
    private final int batchSize;
    private final int leaseSeconds;
    private final int maxAttempts;
    private final int baseRetrySeconds;
    private final Executor executor;
    private final int workerCount;

    public NotificationOutboxProcessor(
            OutboxClaimService claimService,
            DeviceRepository deviceRepository,
            PushNotificationGateway pushGateway,
            UserRepository userRepository,
            PrivateAccessPolicy privateAccessPolicy,
            CloudFrontUrlService downloadUrls,
            @Value(OutboxConstants.BATCH_SIZE_PROPERTY) int batchSize,
            @Value(OutboxConstants.LEASE_SECONDS_PROPERTY) int leaseSeconds,
            @Value(OutboxConstants.MAX_ATTEMPTS_PROPERTY) int maxAttempts,
            @Value(OutboxConstants.BASE_RETRY_SECONDS_PROPERTY) int baseRetrySeconds,
            @Qualifier(OutboxConstants.EXECUTOR_BEAN) Executor executor,
            @Value(OutboxConstants.WORKER_COUNT_PROPERTY) int workerCount
    ) {
        this.claimService = claimService;
        this.deviceRepository = deviceRepository;
        this.pushGateway = pushGateway;
        this.userRepository = userRepository;
        this.privateAccessPolicy = privateAccessPolicy;
        this.downloadUrls = downloadUrls;
        this.batchSize = batchSize;
        this.leaseSeconds = leaseSeconds;
        this.maxAttempts = maxAttempts;
        this.baseRetrySeconds = baseRetrySeconds;
        this.executor = executor;
        this.workerCount = workerCount;
    }

    @Scheduled(fixedDelayString = OutboxConstants.FIXED_DELAY_PROPERTY)
    public void processBatch() {
        int remaining = batchSize;
        while (remaining > 0) {
            List<ClaimedOutboxEvent> events = claimService.claim(Math.min(remaining, workerCount), leaseSeconds);
            if (events.isEmpty()) {
                return;
            }
            CompletableFuture<?>[] tasks = events.stream()
                    .map(event -> CompletableFuture.runAsync(() -> process(event), executor))
                    .toArray(CompletableFuture[]::new);
            CompletableFuture.allOf(tasks).join();
            remaining -= events.size();
        }
    }

    void process(ClaimedOutboxEvent event) {
        try {
            if (privateAccessPolicy.isEnabled()) {
                boolean allowed = userRepository.findFirebaseUidById(event.recipientId())
                        .map(privateAccessPolicy::allows)
                        .orElse(false);
                if (!allowed) {
                    claimService.markSkipped(event, PrivateAccessConstants.ACCESS_DENIED_CODE);
                    return;
                }
            }
            List<Device> devices = deviceRepository
                    .findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(event.recipientId());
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
            pushGateway.send(
                    new PushNotification(
                            device.getFcmToken(),
                            device.getPlatform(),
                            toData(event)
                    )
            );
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
        data.put(NotificationConstants.EVENT_ID, event.id().toString());
        data.put(NotificationConstants.EVENT_TYPE, event.eventType());
        data.put(NotificationConstants.AGGREGATE_ID, event.aggregateId().toString());
        event.payload().forEach((key, value) -> {
            if (value != null) {
                String text = String.valueOf(value);
                if (MessageConstants.EVENT_SENDER_AVATAR_URL.equals(key)) {
                    text = downloadUrls.refreshDownloadUrl(text);
                }
                if (text != null) {
                    data.put(key, text);
                }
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
