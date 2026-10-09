package com.example.chat.service;

import com.example.chat.constants.OutboxConstants;
import com.example.chat.model.NotificationOutbox;
import com.example.chat.model.NotificationOutboxStatus;
import com.example.chat.notification.ClaimedOutboxEvent;
import com.example.chat.repository.NotificationOutboxRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class OutboxClaimService {

    private final NotificationOutboxRepository outboxRepository;

    public OutboxClaimService(NotificationOutboxRepository outboxRepository) {
        this.outboxRepository = outboxRepository;
    }

    @Transactional
    public List<ClaimedOutboxEvent> claim(int batchSize, int leaseSeconds) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime leaseUntil = now.plusSeconds(leaseSeconds);
        return outboxRepository.lockDispatchableBatch(now, batchSize).stream()
                .map(event -> claim(event, leaseUntil))
                .toList();
    }

    @Transactional
    public void markSent(ClaimedOutboxEvent claimedEvent) {
        findCurrentAttempt(claimedEvent).ifPresent(event -> {
            event.setStatus(NotificationOutboxStatus.SENT);
            event.setProcessedAt(LocalDateTime.now());
            event.setLastError(null);
            outboxRepository.save(event);
        });
    }

    @Transactional
    public void markSkipped(ClaimedOutboxEvent claimedEvent, String reason) {
        findCurrentAttempt(claimedEvent).ifPresent(event -> {
            event.setStatus(NotificationOutboxStatus.SKIPPED);
            event.setProcessedAt(LocalDateTime.now());
            event.setLastError(truncate(reason));
            outboxRepository.save(event);
        });
    }

    @Transactional
    public void markFailed(
            ClaimedOutboxEvent claimedEvent,
            String error,
            int maxAttempts,
            int baseRetrySeconds
    ) {
        findCurrentAttempt(claimedEvent).ifPresent(event -> {
            boolean exhausted = event.getAttempts() >= maxAttempts;
            event.setStatus(exhausted ? NotificationOutboxStatus.FAILED : NotificationOutboxStatus.RETRY);
            event.setAvailableAt(exhausted
                    ? LocalDateTime.now()
                    : LocalDateTime.now().plusSeconds(retryDelaySeconds(event.getAttempts(), baseRetrySeconds)));
            event.setLastError(truncate(error));
            outboxRepository.save(event);
        });
    }

    private ClaimedOutboxEvent claim(NotificationOutbox event, LocalDateTime leaseUntil) {
        event.setStatus(NotificationOutboxStatus.PROCESSING);
        event.setAttempts(event.getAttempts() + 1);
        event.setAvailableAt(leaseUntil);
        event.setLastError(null);
        outboxRepository.save(event);
        return new ClaimedOutboxEvent(
                event.getId(),
                event.getAttempts(),
                event.getEventType(),
                event.getAggregateId(),
                event.getRecipient().getId(),
                event.getPayload()
        );
    }

    private java.util.Optional<NotificationOutbox> findCurrentAttempt(ClaimedOutboxEvent claimedEvent) {
        return outboxRepository.findById(claimedEvent.id())
                .filter(event -> event.getStatus() == NotificationOutboxStatus.PROCESSING)
                .filter(event -> event.getAttempts() == claimedEvent.attempt());
    }

    private long retryDelaySeconds(int attempts, int baseRetrySeconds) {
        int exponent = Math.min(
                Math.max(attempts - 1, 0),
                OutboxConstants.MAX_RETRY_EXPONENT
        );
        return (long) baseRetrySeconds * (1L << exponent);
    }

    private String truncate(String error) {
        if (error == null || error.length() <= OutboxConstants.MAX_ERROR_LENGTH) {
            return error;
        }
        return error.substring(0, OutboxConstants.MAX_ERROR_LENGTH);
    }
}
