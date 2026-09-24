package com.example.chat.service;

import com.example.chat.dto.MessageTransferSummary;
import com.example.chat.dto.MessageResponse;
import com.example.chat.model.Message;
import com.example.chat.model.MessageStatus;
import com.example.chat.model.User;
import org.springframework.stereotype.Component;

@Component
public class MessageResponseMapper {

    private final MessageReceiptService receiptService;

    public MessageResponseMapper(MessageReceiptService receiptService) {
        this.receiptService = receiptService;
    }

    public MessageResponse toResponse(Message message, User currentUser) {
        boolean sentByCurrentUser = message.getSender().getId().equals(currentUser.getId());
        MessageTransferSummary transfer = sentByCurrentUser
                ? receiptService.getSummary(message)
                : null;

        return toResponse(message, sentByCurrentUser, transfer);
    }

    public MessageResponse toResponse(
            Message message,
            User currentUser,
            MessageTransferSummary transfer
    ) {
        boolean sentByCurrentUser = message.getSender().getId().equals(currentUser.getId());
        return toResponse(message, sentByCurrentUser, sentByCurrentUser ? transfer : null);
    }

    private MessageResponse toResponse(
            Message message,
            boolean sentByCurrentUser,
            MessageTransferSummary transfer
    ) {
        return new MessageResponse(
                message.getId(),
                message.getConversation().getId(),
                message.getSender().getId(),
                message.getReplyToMessage() == null ? null : message.getReplyToMessage().getId(),
                message.getClientMessageId(),
                message.getMessageType(),
                message.getStatus() == MessageStatus.DELETED ? null : message.getContent(),
                message.getStatus(),
                message.getVersion(),
                transfer,
                message.getCreatedAt(),
                message.getEditedAt(),
                message.getDeletedAt(),
                sentByCurrentUser
        );
    }
}
