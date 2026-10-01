package com.example.chat.service;

import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.constants.MessageConstants;
import com.example.chat.dto.MessageTransferSummary;
import com.example.chat.model.Message;
import com.example.chat.model.MessageTransferStatus;
import com.example.chat.model.MessageReceipt;
import com.example.chat.model.User;
import com.example.chat.repository.ConversationParticipantRepository;
import com.example.chat.repository.MessageReceiptRepository;
import com.example.chat.repository.MessageRepository;
import com.example.chat.repository.projection.PendingDeliveryFrontier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class MessageReceiptService {

    private final MessageReceiptRepository receiptRepository;
    private final MessageRepository messageRepository;
    private final ConversationParticipantRepository participantRepository;
    private final UserService userService;
    private final MessageEventService eventService;

    public MessageReceiptService(
            MessageReceiptRepository receiptRepository,
            MessageRepository messageRepository,
            ConversationParticipantRepository participantRepository,
            UserService userService,
            MessageEventService eventService
    ) {
        this.receiptRepository = receiptRepository;
        this.messageRepository = messageRepository;
        this.participantRepository = participantRepository;
        this.userService = userService;
        this.eventService = eventService;
    }

    @Transactional
    public void createReceipts(Message message, User sender) {
        List<MessageReceipt> receipts = participantRepository
                .findByConversationId(message.getConversation().getId())
                .stream()
                .map(participant -> participant.getUser())
                .filter(user -> !user.getId().equals(sender.getId()))
                .map(user -> new MessageReceipt(message, user))
                .toList();

        receiptRepository.saveAll(receipts);
    }

    @Transactional
    public boolean markDelivered(
            String firebaseUid,
            UUID messageId,
            int requestedVersion
    ) {
        User user = requireUser(firebaseUid);
        Message message = requireMessage(messageId);
        validateVersion(message, requestedVersion);

        MessageReceipt receipt = receiptRepository
                .findByMessageIdAndUserId(messageId, user.getId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.FORBIDDEN,
                        ErrorMessageConstants.MESSAGE_RECEIPT_NOT_FOUND
                ));

        int updated = receiptRepository.markDeliveredIfNeeded(
                messageId,
                user.getId(),
                requestedVersion,
                message.getVersion(),
                LocalDateTime.now()
        );

        if (updated == 0) {
            return false;
        }

        eventService.publishToSender(MessageConstants.DELIVERED_EVENT, message, user);
        return true;
    }

    @Transactional
    public void carryForwardTransferStatus(
            UUID messageId,
            int previousVersion,
            int newVersion
    ) {
        receiptRepository.carryForwardTransferStatus(
                messageId,
                previousVersion,
                newVersion,
                LocalDateTime.now()
        );
    }

    @Transactional
    public boolean markRead(
            String firebaseUid,
            UUID conversationId,
            UUID targetMessageId,
            int requestedVersion
    ) {
        User user = requireUser(firebaseUid);
        Message target = requireMessage(targetMessageId);

        if (!target.getConversation().getId().equals(conversationId)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    ErrorMessageConstants.MESSAGE_NOT_FOUND
            );
        }

        validateVersion(target, requestedVersion);
        int acknowledgedCount = receiptRepository.markQueueReadThrough(
                user.getId(),
                conversationId,
                target.getCreatedAt(),
                target.getId(),
                LocalDateTime.now()
        );

        if (acknowledgedCount > 0) {
            eventService.publishToSender(MessageConstants.READ_EVENT, target, user);
        }

        return acknowledgedCount > 0;
    }

    @Transactional(readOnly = true)
    public MessageTransferSummary getSummary(Message message) {
        List<MessageReceipt> receipts =
                receiptRepository.findByMessageId(message.getId());

        return createSummary(message, receipts);
    }

    @Transactional(readOnly = true)
    public Map<UUID, MessageTransferSummary> getSummaries(Collection<Message> messages) {
        if (messages.isEmpty()) {
            return Map.of();
        }

        Map<UUID, List<MessageReceipt>> receiptsByMessageId = receiptRepository
                .findByMessageIdIn(messages.stream().map(Message::getId).toList())
                .stream()
                .collect(Collectors.groupingBy(receipt -> receipt.getId().getMessageId()));

        return messages.stream().collect(Collectors.toMap(
                Message::getId,
                message -> createSummary(
                        message,
                        receiptsByMessageId.getOrDefault(message.getId(), List.of())
                )
        ));
    }

    @Transactional(readOnly = true)
    public MessageTransferStatus getRecipientStatus(Message message, User user) {
        return receiptRepository.findByMessageIdAndUserId(message.getId(), user.getId())
                .map(receipt -> createRecipientStatus(message, receipt))
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public Map<UUID, MessageTransferStatus> getRecipientStatuses(
            Collection<Message> messages,
            User user
    ) {
        List<Message> incomingMessages = messages.stream()
                .filter(message -> !message.getSender().getId().equals(user.getId()))
                .toList();
        if (incomingMessages.isEmpty()) {
            return Map.of();
        }

        Map<UUID, Message> messagesById = incomingMessages.stream()
                .collect(Collectors.toMap(Message::getId, message -> message));

        return receiptRepository.findByUserIdAndMessageIdIn(user.getId(), messagesById.keySet())
                .stream()
                .collect(Collectors.toMap(
                        receipt -> receipt.getMessage().getId(),
                        receipt -> createRecipientStatus(
                                messagesById.get(receipt.getMessage().getId()),
                                receipt
                        )
                ));
    }

    @Transactional
    public int catchUpDelivered(String firebaseUid) {
        User user = requireUser(firebaseUid);
        LocalDateTime deliveredAt = LocalDateTime.now();

        List<PendingDeliveryFrontier> frontiers =
                receiptRepository.findPendingDeliveryFrontiers(user.getId());

        frontiers.forEach(frontier -> {
            int updated = receiptRepository.markQueueDeliveredThrough(
                    user.getId(),
                    frontier.getConversationId(),
                    frontier.getCreatedAt(),
                    frontier.getMessageId(),
                    deliveredAt
            );

            if (updated > 0) {
                Message message = requireMessage(frontier.getMessageId());
                eventService.publishToSender(
                        MessageConstants.DELIVERED_EVENT,
                        message,
                        user
                );
            }
        });

        return frontiers.size();
    }

    private MessageTransferSummary createSummary(
            Message message,
            List<MessageReceipt> receipts
    ) {
        long delivered = receipts.stream()
                .filter(receipt ->
                        receipt.getDeliveredVersion() >= message.getVersion())
                .count();

        long read = receipts.stream()
                .filter(receipt ->
                        receipt.getReadVersion() >= message.getVersion())
                .count();

        MessageTransferStatus status = read == receipts.size()
                && !receipts.isEmpty()
                ? MessageTransferStatus.READ
                : delivered == receipts.size() && !receipts.isEmpty()
                ? MessageTransferStatus.DELIVERED
                : MessageTransferStatus.SENT;

        return new MessageTransferSummary(
                status,
                receipts.size(),
                delivered,
                read
        );
    }

    private MessageTransferStatus createRecipientStatus(
            Message message,
            MessageReceipt receipt
    ) {
        if (receipt.getReadVersion() >= message.getVersion()) {
            return MessageTransferStatus.READ;
        }
        if (receipt.getDeliveredVersion() >= message.getVersion()) {
            return MessageTransferStatus.DELIVERED;
        }
        return MessageTransferStatus.SENT;
    }

    private User requireUser(String firebaseUid) {
        return userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND
                ));
    }

    private Message requireMessage(UUID messageId) {
        return messageRepository.findById(messageId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.MESSAGE_NOT_FOUND
                ));
    }

    private void validateVersion(Message message, int requestedVersion) {
        if (requestedVersion < 1 || requestedVersion > message.getVersion()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    ErrorMessageConstants.INVALID_MESSAGE_VERSION
            );
        }
    }
}
