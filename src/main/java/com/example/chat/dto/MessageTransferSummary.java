package com.example.chat.dto;

import com.example.chat.model.MessageTransferStatus;

public record MessageTransferSummary(
        MessageTransferStatus status,
        long recipientCount,
        long deliveredCount,
        long readCount
) {
}
