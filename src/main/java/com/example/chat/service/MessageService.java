package com.example.chat.service;

import com.example.chat.dto.MessageCreateRequest;
import com.example.chat.dto.MessagePageResponse;
import com.example.chat.dto.MessageResponse;
import com.example.chat.dto.MessageUpdateRequest;
import com.example.chat.model.*;
import com.example.chat.repository.*;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class MessageService {

    private static final int DEFAULT_PAGE_SIZE = 30;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String MESSAGE_CREATED_EVENT = "MESSAGE_CREATED";

    private final ConversationService conversationService;
    private final ConversationRepository conversationRepository;
    private final ConversationParticipantRepository participantRepository;
    private final MessageRepository messageRepository;
    private final NotificationOutboxRepository outboxRepository;

    public MessageService(
            ConversationService conversationService,
            ConversationRepository conversationRepository,
            ConversationParticipantRepository participantRepository,
            MessageRepository messageRepository,
            NotificationOutboxRepository outboxRepository
    ) {
        this.conversationService = conversationService;
        this.conversationRepository = conversationRepository;
        this.participantRepository = participantRepository;
        this.messageRepository = messageRepository;
        this.outboxRepository = outboxRepository;
    }

    @Transactional(readOnly = true)
    public MessagePageResponse getMessages(String firebaseUid, UUID conversationId, UUID cursor, int requestedSize) {
        User currentUser = conversationService.requireParticipant(firebaseUid, conversationId);
        int size = requestedSize <= 0 ? DEFAULT_PAGE_SIZE : Math.min(requestedSize, MAX_PAGE_SIZE);
        Message cursorMessage = cursor == null ? null : messageRepository.findById(cursor)
                .filter(message -> message.getConversation().getId().equals(conversationId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid message cursor"));
        PageRequest pageRequest = PageRequest.of(0, size);
        Page<Message> page = cursorMessage == null
                ? messageRepository.findByConversationIdOrderByCreatedAtDescIdDesc(conversationId, pageRequest)
                : messageRepository.findPageBeforeCursor(
                        conversationId,
                        cursorMessage.getCreatedAt(),
                        cursorMessage.getId(),
                        pageRequest
                );
        List<MessageResponse> items = page.getContent().stream()
                .map(message -> toResponse(message, currentUser))
                .toList();
        UUID nextCursor = page.hasNext() && !items.isEmpty() ? items.get(items.size() - 1).id() : null;
        return new MessagePageResponse(items, nextCursor, page.hasNext());
    }

    @Transactional
    public MessageResponse create(String firebaseUid, UUID conversationId, MessageCreateRequest request) {
        User sender = conversationService.requireParticipant(firebaseUid, conversationId);
        return messageRepository.findBySenderIdAndClientMessageId(sender.getId(), request.clientMessageId())
                .map(message -> {
                    if (!message.getConversation().getId().equals(conversationId)) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Client message ID is already in use");
                    }
                    return toResponse(message, sender);
                })
                .orElseGet(() -> createMessage(conversationId, request, sender));
    }

    @Transactional
    public MessageResponse update(String firebaseUid, UUID messageId, MessageUpdateRequest request) {
        Message message = requireOwnedMessage(firebaseUid, messageId);
        if (message.getStatus() == MessageStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Deleted message cannot be edited");
        }
        message.setContent(request.content().trim());
        message.setStatus(MessageStatus.EDITED);
        message.setEditedAt(LocalDateTime.now());
        return toResponse(messageRepository.save(message), message.getSender());
    }

    @Transactional
    public void delete(String firebaseUid, UUID messageId) {
        Message message = requireOwnedMessage(firebaseUid, messageId);
        message.setContent(null);
        message.setStatus(MessageStatus.DELETED);
        message.setDeletedAt(LocalDateTime.now());
        messageRepository.save(message);
    }

    @Transactional
    public void markRead(String firebaseUid, UUID conversationId, UUID messageId) {
        User currentUser = conversationService.requireParticipant(firebaseUid, conversationId);
        Message message = messageRepository.findById(messageId)
                .filter(candidate -> candidate.getConversation().getId().equals(conversationId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message does not belong to conversation"));
        ConversationParticipant participant = participantRepository
                .findByConversationIdAndUserId(conversationId, currentUser.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
        if (participant.getLastReadAt() == null || participant.getLastReadAt().isBefore(message.getCreatedAt())) {
            participant.setLastReadMessage(message);
            participant.setLastReadAt(message.getCreatedAt());
            participantRepository.save(participant);
        }
    }

    private MessageResponse createMessage(UUID conversationId, MessageCreateRequest request, User sender) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
        Message message = new Message();
        message.setConversation(conversation);
        message.setSender(sender);
        message.setClientMessageId(request.clientMessageId());
        message.setContent(request.content().trim());
        message.setMessageType(request.messageType() == null ? MessageType.TEXT : request.messageType());
        if (request.replyToMessageId() != null) {
            Message reply = messageRepository.findById(request.replyToMessageId())
                    .filter(candidate -> candidate.getConversation().getId().equals(conversationId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reply message not found"));
            message.setReplyToMessage(reply);
        }
        Message saved = messageRepository.save(message);
        participantRepository.findByConversationIdAndUserId(conversationId, sender.getId())
                .ifPresent(participant -> {
                    participant.setLastReadMessage(saved);
                    participant.setLastReadAt(saved.getCreatedAt());
                    participantRepository.save(participant);
                });
        conversation.setLastMessage(saved);
        conversation.setLastMessageAt(saved.getCreatedAt());
        conversationRepository.save(conversation);
        createOutboxEvents(saved, sender);
        return toResponse(saved, sender);
    }

    private void createOutboxEvents(Message message, User sender) {
        participantRepository.findByConversationId(message.getConversation().getId()).stream()
                .map(ConversationParticipant::getUser)
                .filter(recipient -> !recipient.getId().equals(sender.getId()))
                .forEach(recipient -> {
                    NotificationOutbox event = new NotificationOutbox();
                    event.setEventType(MESSAGE_CREATED_EVENT);
                    event.setAggregateId(message.getId());
                    event.setRecipient(recipient);
                    event.setPayload(Map.of(
                            "messageId", message.getId().toString(),
                            "conversationId", message.getConversation().getId().toString(),
                            "senderId", sender.getId().toString(),
                            "messageType", message.getMessageType().name()
                    ));
                    outboxRepository.save(event);
                });
    }

    private Message requireOwnedMessage(String firebaseUid, UUID messageId) {
        Message message = messageRepository.findById(messageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Message not found"));
        User currentUser = conversationService.requireParticipant(firebaseUid, message.getConversation().getId());
        if (!message.getSender().getId().equals(currentUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the sender can change this message");
        }
        return message;
    }

    static MessageResponse toResponse(Message message, User currentUser) {
        return new MessageResponse(
                message.getId(),
                message.getConversation().getId(),
                message.getSender().getId(),
                message.getReplyToMessage() == null ? null : message.getReplyToMessage().getId(),
                message.getClientMessageId(),
                message.getMessageType(),
                message.getStatus() == MessageStatus.DELETED ? null : message.getContent(),
                message.getStatus(),
                message.getCreatedAt(),
                message.getEditedAt(),
                message.getDeletedAt(),
                message.getSender().getId().equals(currentUser.getId())
        );
    }
}
