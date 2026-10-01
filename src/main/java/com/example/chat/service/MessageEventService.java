package com.example.chat.service;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Service;

import com.example.chat.constants.MessageConstants;
import com.example.chat.model.ConversationParticipant;
import com.example.chat.model.Message;
import com.example.chat.model.NotificationOutbox;
import com.example.chat.model.User;
import com.example.chat.repository.ConversationParticipantRepository;
import com.example.chat.repository.NotificationOutboxRepository;

@Service
public class MessageEventService {

    private final ConversationParticipantRepository participantRepository;
    private final NotificationOutboxRepository outboxRepository;
    private final S3StorageService s3StorageService;

    public MessageEventService(
            ConversationParticipantRepository participantRepository,
            NotificationOutboxRepository outboxRepository,
            S3StorageService s3StorageService
    ) {
        this.participantRepository = participantRepository;
        this.outboxRepository = outboxRepository;
        this.s3StorageService = s3StorageService;
    }

    public void publishToOtherParticipants(String eventType, Message message, User actor) {
        participantRepository.findByConversationId(message.getConversation().getId()).stream()
                .map(ConversationParticipant::getUser)
                .filter(recipient -> !recipient.getId().equals(actor.getId()))
                .forEach(recipient -> save(eventType, message, actor, recipient));
    }

    public void publishToSender(String eventType, Message message, User actor) {
        save(eventType, message, actor, message.getSender());
    }

    private void save(String eventType, Message message, User actor, User recipient) {
        Map<String, Object> payload = new LinkedHashMap<>();
        User sender = message.getSender();
        payload.put(MessageConstants.EVENT_MESSAGE_ID, message.getId().toString());
        payload.put(MessageConstants.EVENT_CONVERSATION_ID, message.getConversation().getId().toString());
        payload.put(MessageConstants.EVENT_SENDER_ID, message.getSender().getId().toString());
        payload.put(MessageConstants.EVENT_USER_ID, actor.getId().toString());
        payload.put(MessageConstants.EVENT_MESSAGE_TYPE, message.getMessageType().name());
        payload.put(MessageConstants.EVENT_VERSION, message.getVersion());
        payload.put(
                MessageConstants.EVENT_SENDER_NAME,
                resolveDisplayName(sender)
        );
        putIfPresent(
                payload,
                MessageConstants.EVENT_SENDER_AVATAR_URL,
                s3StorageService.createDownloadUrl(sender.getAvatarObjectKey())
        );
        boolean hasSnapshot = supportsSnapshot(eventType) && fitsRealtimePayload(message.getContent());
        payload.put(MessageConstants.EVENT_HAS_SNAPSHOT, hasSnapshot);

        if (hasSnapshot) {
            payload.put(MessageConstants.EVENT_CLIENT_MESSAGE_ID, message.getClientMessageId());
            payload.put(MessageConstants.EVENT_STATUS, message.getStatus().name());
            payload.put(MessageConstants.EVENT_CREATED_AT, message.getCreatedAt().toString());
            putIfPresent(
                    payload,
                    MessageConstants.EVENT_REPLY_TO_MESSAGE_ID,
                    message.getReplyToMessage() == null
                    ? null
                    : message.getReplyToMessage().getId().toString()
            );
            putIfPresent(payload, MessageConstants.EVENT_CONTENT, message.getContent());
            putIfPresent(
                    payload,
                    MessageConstants.EVENT_EDITED_AT,
                    message.getEditedAt() == null ? null : message.getEditedAt().toString()
            );
            putIfPresent(
                    payload,
                    MessageConstants.EVENT_DELETED_AT,
                    message.getDeletedAt() == null ? null : message.getDeletedAt().toString()
            );
        }

        addNotificationContent(eventType, message.getContent(), payload);

        NotificationOutbox event = new NotificationOutbox();
        event.setEventType(eventType);
        event.setAggregateId(message.getId());
        event.setRecipient(recipient);
        event.setPayload(Map.copyOf(payload));
        outboxRepository.save(event);
    }

    private boolean supportsSnapshot(String eventType) {
        return MessageConstants.CREATED_EVENT.equals(eventType)
                || MessageConstants.UPDATED_EVENT.equals(eventType)
                || MessageConstants.DELETED_EVENT.equals(eventType);
    }

    private boolean fitsRealtimePayload(String content) {
        return content == null
                || content.getBytes(StandardCharsets.UTF_8).length
                <= MessageConstants.MAX_REALTIME_CONTENT_BYTES;
    }

    private void addNotificationContent(
            String eventType,
            String content,
            Map<String, Object> payload
    ) {
        if (!supportsNotificationContent(eventType)
                || payload.containsKey(MessageConstants.EVENT_CONTENT)) {
            return;
        }

        putIfPresent(
                payload,
                MessageConstants.EVENT_CONTENT,
                truncateNotificationContent(content)
        );
    }

    private String truncateNotificationContent(String content) {
        if (content == null) {
            return null;
        }

        int codePointCount = content.codePointCount(0, content.length());
        if (codePointCount <= MessageConstants.MAX_NOTIFICATION_CONTENT_CHARACTERS) {
            return content;
        }

        int suffixLength = MessageConstants.NOTIFICATION_CONTENT_SUFFIX.length();
        int contentLength = MessageConstants.MAX_NOTIFICATION_CONTENT_CHARACTERS - suffixLength;
        int endIndex = content.offsetByCodePoints(0, contentLength);
        return content.substring(0, endIndex) + MessageConstants.NOTIFICATION_CONTENT_SUFFIX;
    }

    private void putIfPresent(Map<String, Object> payload, String key, Object value) {
        if (value != null) {
            payload.put(key, value);
        }
    }

    private String resolveDisplayName(User user) {
        String fullName = Stream.of(user.getFirstName(), user.getLastName())
                .filter(value -> value != null && !value.isBlank())
                .collect(Collectors.joining(" "));

        return fullName.isBlank() ? user.getUsername() : fullName;
    }

    private boolean supportsNotificationContent(String eventType) {
        return MessageConstants.CREATED_EVENT.equals(eventType)
                || MessageConstants.UPDATED_EVENT.equals(eventType);
    }
}
