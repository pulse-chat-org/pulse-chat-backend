package com.example.chat.service;

import com.example.chat.config.S3Properties;
import com.example.chat.constants.StorageConstants;
import com.example.chat.constants.StorageQuotaConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;

@Service
public class MediaStorageMaintenanceService implements ApplicationRunner {
    private static final Logger LOGGER = LoggerFactory.getLogger(MediaStorageMaintenanceService.class);
    private final MediaStorageQuotaService quota;
    private final S3Client s3;
    private final S3Properties properties;
    private final boolean initialize;
    private final boolean uploadEnabled;
    private final boolean cleanupEnabled;
    private final int batchSize;
    private final long graceSeconds;
    private final long retryMillis;
    private final int maxAttempts;
    private volatile boolean ready;

    public MediaStorageMaintenanceService(MediaStorageQuotaService quota, S3Client s3, S3Properties properties,
            @Value(StorageQuotaConstants.INITIALIZE) boolean initialize,
            @Value(StorageConstants.UPLOAD_ENABLED_PROPERTY) boolean uploadEnabled,
            @Value(StorageQuotaConstants.CLEANUP_ENABLED) boolean cleanupEnabled,
            @Value(StorageQuotaConstants.CLEANUP_BATCH) int batchSize,
            @Value(StorageQuotaConstants.ORPHAN_GRACE) long graceSeconds,
            @Value(StorageQuotaConstants.CLEANUP_DELAY) long retryMillis,
            @Value(StorageQuotaConstants.CLEANUP_MAX_ATTEMPTS) int maxAttempts) {
        if (batchSize <= 0 || graceSeconds <= 0 || retryMillis <= 0 || maxAttempts <= 0) {
            throw new IllegalArgumentException(StorageQuotaConstants.INVALID_CONFIG);
        }
        this.quota = quota;
        this.s3 = s3;
        this.properties = properties;
        this.initialize = initialize;
        this.uploadEnabled = uploadEnabled;
        this.cleanupEnabled = cleanupEnabled;
        this.batchSize = batchSize;
        this.graceSeconds = graceSeconds;
        this.retryMillis = retryMillis;
        this.maxAttempts = maxAttempts;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!quota.isEnabled()) {
            return;
        }
        var versioning = s3.getBucketVersioning(GetBucketVersioningRequest.builder().bucket(properties.bucket()).build());
        if (versioning.statusAsString() != null && !versioning.statusAsString().isBlank()) {
            throw new IllegalStateException(StorageQuotaConstants.VERSIONING_UNSUPPORTED);
        }
        if (initialize) {
            if (uploadEnabled || cleanupEnabled) {
                throw new IllegalStateException(StorageQuotaConstants.INITIALIZE_OFFLINE);
            }
            quota.initialize(s3.listObjectsV2Paginator(ListObjectsV2Request.builder()
                    .bucket(properties.bucket()).build()).contents());
        }
        quota.verifyInventory();
        ready = true;
    }

    @Scheduled(fixedDelayString = StorageQuotaConstants.CLEANUP_DELAY)
    public void cleanup() {
        if (!ready || !cleanupEnabled || initialize) {
            return;
        }
        for (String key : quota.cleanupBatch(batchSize, graceSeconds, retryMillis, maxAttempts)) {
            try {
                s3.deleteObject(DeleteObjectRequest.builder().bucket(properties.bucket()).key(key).build());
                quota.deleted(key);
            } catch (RuntimeException exception) {
                LOGGER.warn(StorageQuotaConstants.CLEANUP_FAILED, exception);
            }
        }
    }
}
