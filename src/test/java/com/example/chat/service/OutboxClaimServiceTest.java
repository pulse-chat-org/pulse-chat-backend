package com.example.chat.service;

import com.example.chat.model.NotificationOutbox;
import com.example.chat.model.NotificationOutboxStatus;
import com.example.chat.model.User;
import com.example.chat.notification.ClaimedOutboxEvent;
import com.example.chat.repository.NotificationOutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxClaimServiceTest {

    @Mock
    private NotificationOutboxRepository outboxRepository;

    private OutboxClaimService claimService;

    @BeforeEach
    void setUp() {
        claimService = new OutboxClaimService(outboxRepository);
    }

    @Test
    void claimMarksEventsProcessingAndCreatesLease() {
        NotificationOutbox event = event(0);
        when(outboxRepository.lockDispatchableBatch(any(LocalDateTime.class), eq(10)))
                .thenReturn(List.of(event));

        LocalDateTime before = LocalDateTime.now();
        List<ClaimedOutboxEvent> claimed = claimService.claim(10, 60);

        assertThat(claimed).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(event.getId());
            assertThat(item.attempt()).isEqualTo(1);
            assertThat(item.recipientId()).isEqualTo(event.getRecipient().getId());
        });
        assertThat(event.getStatus()).isEqualTo(NotificationOutboxStatus.PROCESSING);
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getAvailableAt()).isAfter(before.plusSeconds(59));
        verify(outboxRepository).save(event);
    }

    @Test
    void markSentCompletesCurrentAttempt() {
        NotificationOutbox event = event(1);
        event.setStatus(NotificationOutboxStatus.PROCESSING);
        ClaimedOutboxEvent claimed = claimed(event, 1);
        when(outboxRepository.findById(event.getId())).thenReturn(Optional.of(event));

        claimService.markSent(claimed);

        assertThat(event.getStatus()).isEqualTo(NotificationOutboxStatus.SENT);
        assertThat(event.getProcessedAt()).isNotNull();
        assertThat(event.getLastError()).isNull();
        verify(outboxRepository).save(event);
    }

    @Test
    void markSentIgnoresStaleAttempt() {
        NotificationOutbox event = event(2);
        event.setStatus(NotificationOutboxStatus.PROCESSING);
        when(outboxRepository.findById(event.getId())).thenReturn(Optional.of(event));

        claimService.markSent(claimed(event, 1));

        verify(outboxRepository, never()).save(any(NotificationOutbox.class));
    }

    @Test
    void markFailedSchedulesRetryBeforeAttemptLimit() {
        NotificationOutbox event = event(2);
        event.setStatus(NotificationOutboxStatus.PROCESSING);
        ClaimedOutboxEvent claimed = claimed(event, 2);
        when(outboxRepository.findById(event.getId())).thenReturn(Optional.of(event));

        LocalDateTime before = LocalDateTime.now();
        claimService.markFailed(claimed, "temporary", 5, 10);

        assertThat(event.getStatus()).isEqualTo(NotificationOutboxStatus.RETRY);
        assertThat(event.getAvailableAt()).isAfter(before.plusSeconds(19));
        assertThat(event.getLastError()).isEqualTo("temporary");
    }

    @Test
    void markFailedStopsAfterAttemptLimitAndTruncatesError() {
        NotificationOutbox event = event(5);
        event.setStatus(NotificationOutboxStatus.PROCESSING);
        ClaimedOutboxEvent claimed = claimed(event, 5);
        when(outboxRepository.findById(event.getId())).thenReturn(Optional.of(event));

        claimService.markFailed(claimed, "x".repeat(5000), 5, 10);

        assertThat(event.getStatus()).isEqualTo(NotificationOutboxStatus.FAILED);
        assertThat(event.getLastError()).hasSize(4000);
    }

    private NotificationOutbox event(int attempts) {
        User recipient = new User();
        recipient.setId(UUID.randomUUID());
        NotificationOutbox event = new NotificationOutbox();
        event.setId(UUID.randomUUID());
        event.setEventType("MESSAGE_CREATED");
        event.setAggregateId(UUID.randomUUID());
        event.setRecipient(recipient);
        event.setPayload(Map.of("messageId", UUID.randomUUID().toString()));
        event.setAttempts(attempts);
        return event;
    }

    private ClaimedOutboxEvent claimed(NotificationOutbox event, int attempt) {
        return new ClaimedOutboxEvent(
                event.getId(),
                attempt,
                event.getEventType(),
                event.getAggregateId(),
                event.getRecipient().getId(),
                event.getPayload()
        );
    }
}
