package com.example.chat.service;

import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.constants.MessageConstants;
import com.example.chat.dto.MessageCreateRequest;
import com.example.chat.dto.MessagePageResponse;
import com.example.chat.dto.MessageResponse;
import com.example.chat.dto.MessageTransferSummary;
import com.example.chat.dto.MessageUpdateRequest;
import com.example.chat.model.*;
import com.example.chat.repository.*;
import org.springframework.data.domain.Slice;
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

    private final ConversationService conversationService;
    private final ConversationRepository conversationRepository;
    private final ConversationParticipantRepository participantRepository;
    private final MessageRepository messageRepository;
    private final MessageReceiptService receiptService;
    private final MessageEventService eventService;
    private final MessageResponseMapper responseMapper;

    public MessageService(
            ConversationService conversationService,
            ConversationRepository conversationRepository,
            ConversationParticipantRepository participantRepository,
            MessageRepository messageRepository,
            MessageReceiptService receiptService,
            MessageEventService eventService,
            MessageResponseMapper responseMapper
    ) {
        this.conversationService = conversationService;
        this.conversationRepository = conversationRepository;
        this.participantRepository = participantRepository;
        this.messageRepository = messageRepository;
        this.receiptService = receiptService;
        this.eventService = eventService;
        this.responseMapper = responseMapper;
    }

    @Transactional(readOnly = true)
    public MessagePageResponse getMessages(String firebaseUid, UUID conversationId, UUID cursor, int requestedSize, boolean newer) {
        User currentUser = conversationService.requireParticipant(firebaseUid, conversationId);
        int size = requestedSize <= 0
                ? MessageConstants.DEFAULT_PAGE_SIZE
                : Math.min(requestedSize, MessageConstants.MAX_PAGE_SIZE);
        Message cursorMessage = cursor == null ? null : messageRepository.findById(cursor)
                .filter(message -> message.getConversation().getId().equals(conversationId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        ErrorMessageConstants.INVALID_MESSAGE_CURSOR));
        PageRequest pageRequest = PageRequest.of(0, size);
        Slice<Message> page = cursorMessage == null
                ? messageRepository.findByConversationIdOrderByCreatedAtDescIdDesc(conversationId, pageRequest)
                : newer ? messageRepository.findPageAfterCursor(
                        conversationId, cursorMessage.getCreatedAt(), cursorMessage.getId(), pageRequest
                ) : messageRepository.findPageBeforeCursor(
                        conversationId,
                        cursorMessage.getCreatedAt(),
                        cursorMessage.getId(),
                        pageRequest
                );
        List<Message> messages = newer && cursorMessage != null ? page.getContent().reversed() : page.getContent();
        List<Message> outgoingMessages = messages.stream()
                .filter(message -> message.getSender().getId().equals(currentUser.getId()))
                .toList();
        Map<UUID, MessageTransferSummary> transferSummaries =
                receiptService.getSummaries(outgoingMessages);
        Map<UUID, MessageTransferStatus> recipientStatuses =
                receiptService.getRecipientStatuses(messages, currentUser);
        List<MessageResponse> items = messages.stream()
                .map(message -> responseMapper.toResponse(
                        message,
                        currentUser,
                        transferSummaries.get(message.getId()),
                        recipientStatuses.get(message.getId())
                ))
                .toList();
        boolean hasMore = newer && cursorMessage != null || page.hasNext();
        boolean hasNewer = cursorMessage != null && (!newer || page.hasNext());
        UUID nextCursor = hasMore && !items.isEmpty() ? items.getLast().id() : null;
        UUID previousCursor = hasNewer && !items.isEmpty() ? items.getFirst().id() : null;
        return new MessagePageResponse(items, nextCursor, hasMore, previousCursor, hasNewer);
    }

    @Transactional
    public MessageResponse create(String firebaseUid, UUID conversationId, MessageCreateRequest request) {
        User sender = conversationService.requireParticipant(firebaseUid, conversationId);
        return messageRepository.findBySenderIdAndClientMessageId(sender.getId(), request.clientMessageId())
                .map(message -> {
                    if (!message.getConversation().getId().equals(conversationId)) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                ErrorMessageConstants.CLIENT_MESSAGE_ID_IN_USE);
                    }
                    return responseMapper.toResponse(message, sender);
                })
                .orElseGet(() -> createMessage(conversationId, request, sender));
    }

    @Transactional
    public MessageResponse update(String firebaseUid, UUID messageId, MessageUpdateRequest request) {
        Message message = requireOwnedMessage(firebaseUid, messageId);
        if (message.getStatus() == MessageStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    ErrorMessageConstants.DELETED_MESSAGE_EDIT);
        }
        int previousVersion = message.getVersion();
        message.setContent(request.content().trim());
        message.setStatus(MessageStatus.EDITED);
        message.setVersion(previousVersion + 1);
        message.setEditedAt(LocalDateTime.now());
        Message saved = messageRepository.save(message);
        receiptService.carryForwardTransferStatus(
                saved.getId(),
                previousVersion,
                saved.getVersion()
        );
        eventService.publishToOtherParticipants(MessageConstants.UPDATED_EVENT, saved, saved.getSender());
        return responseMapper.toResponse(saved, saved.getSender());
    }

    @Transactional
    public MessageResponse delete(String firebaseUid, UUID messageId) {
        Message message = requireOwnedMessage(firebaseUid, messageId);
        if (message.getStatus() == MessageStatus.DELETED) {
            return responseMapper.toResponse(message, message.getSender());
        }
        int previousVersion = message.getVersion();
        message.setContent(null);
        message.setStatus(MessageStatus.DELETED);
        message.setVersion(previousVersion + 1);
        message.setDeletedAt(LocalDateTime.now());
        Message saved = messageRepository.save(message);
        receiptService.carryForwardTransferStatus(
                saved.getId(),
                previousVersion,
                saved.getVersion()
        );
        eventService.publishToOtherParticipants(MessageConstants.DELETED_EVENT, saved, saved.getSender());
        return responseMapper.toResponse(saved, saved.getSender());
    }

    @Transactional
    public void markRead(String firebaseUid, UUID conversationId, UUID messageId, int version) {
        User currentUser = conversationService.requireParticipant(firebaseUid, conversationId);
        Message message = messageRepository.findById(messageId)
                .filter(candidate -> candidate.getConversation().getId().equals(conversationId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        ErrorMessageConstants.MESSAGE_CONVERSATION_MISMATCH));
        receiptService.markRead(firebaseUid, conversationId, messageId, version);
        ConversationParticipant participant = participantRepository
                .findByConversationIdAndUserId(conversationId, currentUser.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONVERSATION_NOT_FOUND));
        if (participant.getLastReadAt() == null || participant.getLastReadAt().isBefore(message.getCreatedAt())) {
            participant.setLastReadMessage(message);
            participant.setLastReadAt(message.getCreatedAt());
            participantRepository.save(participant);
        }
    }

    private MessageResponse createMessage(UUID conversationId, MessageCreateRequest request, User sender) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONVERSATION_NOT_FOUND));
        Message message = new Message();
        message.setConversation(conversation);
        message.setSender(sender);
        message.setClientMessageId(request.clientMessageId());
        message.setContent(request.content().trim());
        message.setMessageType(request.messageType() == null ? MessageType.TEXT : request.messageType());
        if (request.replyToMessageId() != null) {
            Message reply = messageRepository.findById(request.replyToMessageId())
                    .filter(candidate -> candidate.getConversation().getId().equals(conversationId))
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            ErrorMessageConstants.REPLY_MESSAGE_NOT_FOUND));
            message.setReplyToMessage(reply);
        }
        Message saved = messageRepository.save(message);
        receiptService.createReceipts(saved, sender);
        participantRepository.findByConversationIdAndUserId(conversationId, sender.getId())
                .ifPresent(participant -> {
                    participant.setLastReadMessage(saved);
                    participant.setLastReadAt(saved.getCreatedAt());
                    participantRepository.save(participant);
                });
        conversation.setLastMessage(saved);
        conversation.setLastMessageAt(saved.getCreatedAt());
        conversationRepository.save(conversation);
        eventService.publishToOtherParticipants(MessageConstants.CREATED_EVENT, saved, sender);
        return responseMapper.toResponse(saved, sender);
    }

    private Message requireOwnedMessage(String firebaseUid, UUID messageId) {
        Message message = messageRepository.findById(messageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.MESSAGE_NOT_FOUND));
        User currentUser = conversationService.requireParticipant(firebaseUid, message.getConversation().getId());
        if (!message.getSender().getId().equals(currentUser.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    ErrorMessageConstants.MESSAGE_OWNER_REQUIRED);
        }
        return message;
    }

    public boolean markDelivered(String firebaseUid, UUID messageId, int version) {
        return receiptService.markDelivered(firebaseUid, messageId, version);
    }

    public int catchUpDelivered(String firebaseUid) {
        return receiptService.catchUpDelivered(firebaseUid);
    }
}
