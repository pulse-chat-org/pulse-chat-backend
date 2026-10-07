package com.example.chat.constants;

public final class OutboxConstants {

    public static final String ENABLED_PROPERTY = "notification.outbox.enabled";
    public static final String ENABLED_VALUE = "true";
    public static final String BATCH_SIZE_PROPERTY = "${notification.outbox.batch-size:50}";
    public static final String WORKER_COUNT_PROPERTY = "${notification.outbox.worker-count:8}";
    public static final String EXECUTOR_BEAN = "notificationOutboxExecutor";
    public static final String INVALID_WORKER_COUNT = "Outbox worker count must be positive";
    public static final String LEASE_SECONDS_PROPERTY = "${notification.outbox.lease-seconds:60}";
    public static final String MAX_ATTEMPTS_PROPERTY = "${notification.outbox.max-attempts:5}";
    public static final String BASE_RETRY_SECONDS_PROPERTY = "${notification.outbox.base-retry-seconds:10}";
    public static final String FIXED_DELAY_PROPERTY = "${notification.outbox.fixed-delay-ms:1000}";
    public static final int MAX_ERROR_LENGTH = 4000;
    public static final int MAX_RETRY_EXPONENT = 10;

    private OutboxConstants() {
    }
}
