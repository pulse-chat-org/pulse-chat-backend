package com.example.chat.model;

public enum NotificationOutboxStatus {
    PENDING,
    PROCESSING,
    SENT,
    SKIPPED,
    RETRY,
    FAILED
}
