package com.example.chat.service;

import com.example.chat.model.Device;
import com.example.chat.notification.ClaimedOutboxEvent;
import com.example.chat.notification.PushNotification;
import com.example.chat.notification.PushNotificationException;
import com.example.chat.notification.PushNotificationGateway;
import com.example.chat.repository.DeviceRepository;
import com.example.chat.repository.UserRepository;
import com.example.chat.security.PrivateAccessPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationOutboxProcessorTest {

    @Mock
    private OutboxClaimService claimService;

    @Mock
    private DeviceRepository deviceRepository;

    @Mock
    private PushNotificationGateway pushGateway;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PrivateAccessPolicy privateAccessPolicy;

    @Mock
    private CloudFrontUrlService downloadUrls;

    private NotificationOutboxProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new NotificationOutboxProcessor(
                claimService,
                deviceRepository,
                pushGateway,
                userRepository,
                privateAccessPolicy,
                downloadUrls,
                50,
                60,
                5,
                10,
                Runnable::run,
                8
        );
    }

    @Test
    void processBatchClaimsConfiguredBatch() {
        ClaimedOutboxEvent event = event();
        when(claimService.claim(8, 60)).thenReturn(List.of(event), List.of());
        when(deviceRepository.findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(event.recipientId()))
                .thenReturn(List.of());

        processor.processBatch();

        verify(claimService).markSent(event);
    }

    @Test
    void processMarksSentWhenRecipientHasNoRegisteredDevice() {
        ClaimedOutboxEvent event = event();
        when(deviceRepository.findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(event.recipientId()))
                .thenReturn(List.of());

        processor.process(event);

        verify(pushGateway, never()).send(any(PushNotification.class));
        verify(claimService).markSent(event);
    }

    @Test
    void processSendsDataPayloadAndMarksSent() {
        ClaimedOutboxEvent event = event();
        Device device = device("token-1");
        when(deviceRepository.findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(event.recipientId()))
                .thenReturn(List.of(device));
        when(pushGateway.send(any(PushNotification.class))).thenReturn("firebase-message-id");

        processor.process(event);

        ArgumentCaptor<PushNotification> notificationCaptor = ArgumentCaptor.forClass(PushNotification.class);
        verify(pushGateway).send(notificationCaptor.capture());
        assertThat(notificationCaptor.getValue().token()).isEqualTo("token-1");
        assertThat(notificationCaptor.getValue().data()).containsEntry("eventId", event.id().toString());
        assertThat(notificationCaptor.getValue().data()).containsEntry("eventType", "MESSAGE_CREATED");
        assertThat(notificationCaptor.getValue().data()).containsEntry("messageId", "message-1");
        verify(claimService).markSent(event);
    }

    @Test
    void processDisablesInvalidTokenAndCompletesEvent() {
        ClaimedOutboxEvent event = event();
        Device device = device("invalid-token");
        when(deviceRepository.findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(event.recipientId()))
                .thenReturn(List.of(device));
        when(pushGateway.send(any(PushNotification.class))).thenThrow(
                new PushNotificationException("unregistered", new RuntimeException(), true)
        );

        processor.process(event);

        assertThat(device.getFcmToken()).isNull();
        assertThat(device.isEnabled()).isFalse();
        verify(deviceRepository).save(device);
        verify(claimService).markSent(event);
        verify(claimService, never()).markFailed(any(), any(), any(Integer.class), any(Integer.class));
    }

    @Test
    void processSchedulesRetryForTransientFailure() {
        ClaimedOutboxEvent event = event();
        Device device = device("token-1");
        when(deviceRepository.findByUserIdAndEnabledTrueAndFcmTokenIsNotNull(event.recipientId()))
                .thenReturn(List.of(device));
        when(pushGateway.send(any(PushNotification.class))).thenThrow(
                new PushNotificationException("temporarily unavailable", new RuntimeException(), false)
        );

        processor.process(event);

        verify(claimService).markFailed(event, "temporarily unavailable", 5, 10);
        verify(claimService, never()).markSent(event);
    }

    private ClaimedOutboxEvent event() {
        return new ClaimedOutboxEvent(
                UUID.randomUUID(),
                1,
                "MESSAGE_CREATED",
                UUID.randomUUID(),
                UUID.randomUUID(),
                Map.of("messageId", "message-1", "nullable", "value")
        );
    }

    private Device device(String token) {
        Device device = new Device();
        device.setId(UUID.randomUUID());
        device.setFcmToken(token);
        device.setEnabled(true);
        return device;
    }
}
