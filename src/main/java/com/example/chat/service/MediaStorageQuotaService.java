package com.example.chat.service;

import com.example.chat.config.S3Properties;
import com.example.chat.constants.StorageConstants;
import com.example.chat.constants.StorageQuotaConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.services.s3.model.S3Object;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class MediaStorageQuotaService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final S3Properties properties;
    private final boolean enabled;
    private final long userLimit;
    private final long globalLimit;
    private volatile boolean invalidated;
    private volatile boolean verified;

    public MediaStorageQuotaService(JdbcTemplate jdbc, PlatformTransactionManager manager,
            S3Properties properties,
            @Value(StorageQuotaConstants.ENABLED) boolean enabled,
            @Value(StorageQuotaConstants.USER_LIMIT) long userLimit,
            @Value(StorageQuotaConstants.GLOBAL_LIMIT) long globalLimit) {
        if (userLimit <= 0 || globalLimit <= 0) {
            throw new IllegalArgumentException(StorageQuotaConstants.INVALID_CONFIG);
        }
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.properties = properties;
        this.enabled = enabled;
        this.userLimit = userLimit;
        this.globalLimit = globalLimit;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void verifyInventory() {
        transaction.executeWithoutResult(status -> requireReady());
        verified = true;
    }

    private void requireReady() {
        var row = jdbc.queryForMap("""
                SELECT initialized, bucket_name FROM media_storage_usage
                WHERE scope = ? AND subject = ? FOR UPDATE
                """, StorageQuotaConstants.GLOBAL, StorageQuotaConstants.ENVIRONMENT);
        if (!Boolean.TRUE.equals(row.get("initialized"))
                || !properties.bucket().equals(row.get("bucket_name"))) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, StorageQuotaConstants.NOT_READY);
        }
    }

    public void initialize(Iterable<S3Object> objects) {
        transaction.executeWithoutResult(status -> {
            jdbc.queryForMap("SELECT subject FROM media_storage_usage WHERE scope = ? AND subject = ? FOR UPDATE",
                    StorageQuotaConstants.GLOBAL, StorageQuotaConstants.ENVIRONMENT);
            jdbc.update("DELETE FROM media_storage_objects");
            jdbc.update("DELETE FROM media_storage_usage WHERE scope = ?", StorageQuotaConstants.USER);
            jdbc.update("UPDATE media_storage_usage SET used_bytes = 0, initialized = false WHERE scope = ?",
                    StorageQuotaConstants.GLOBAL);
            for (S3Object object : objects) {
                String bundle = avatarBundle(object.key());
                String owner = bundle == null ? StorageQuotaConstants.UNASSIGNED : avatarOwner(bundle);
                jdbc.update("""
                        INSERT INTO media_storage_objects
                        (object_key, bundle_key, owner_subject, byte_size, state)
                        VALUES (?, ?, ?, ?, ?)
                        """, object.key(), bundle, owner, object.size(),
                        bundle == null ? StorageQuotaConstants.IMPORTED : StorageQuotaConstants.ACTIVE);
                addUsage(StorageQuotaConstants.GLOBAL, StorageQuotaConstants.ENVIRONMENT, object.size());
                addUsage(StorageQuotaConstants.USER, owner, object.size());
            }
            jdbc.update("""
                    UPDATE media_storage_objects SET state = ?
                    WHERE state = ? AND bundle_key IS NOT NULL
                      AND NOT EXISTS (SELECT 1 FROM users WHERE avatar_object_key = media_storage_objects.bundle_key)
                    """, StorageQuotaConstants.DELETE_PENDING, StorageQuotaConstants.ACTIVE);
            jdbc.update("UPDATE media_storage_usage SET initialized = true, bucket_name = ? WHERE scope = ?",
                    properties.bucket(), StorageQuotaConstants.GLOBAL);
        });
    }

    public void reserve(UUID userId, String bundle, Map<String, Long> sizes) {
        if (!enabled) {
            invalidateInventory();
            return;
        }
        if (!verified) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, StorageQuotaConstants.NOT_READY);
        }
        long bytes = sizes.values().stream().reduce(0L, Math::addExact);
        transaction.executeWithoutResult(status -> {
            requireReady();
            consume(StorageQuotaConstants.GLOBAL, StorageQuotaConstants.ENVIRONMENT,
                    bytes, globalLimit, StorageQuotaConstants.GLOBAL_FULL);
            consume(StorageQuotaConstants.USER, userId.toString(), bytes, userLimit, StorageQuotaConstants.USER_FULL);
            sizes.forEach((key, size) -> jdbc.update("""
                    INSERT INTO media_storage_objects
                    (object_key, bundle_key, owner_subject, byte_size, state)
                    VALUES (?, ?, ?, ?, ?)
                    """, key, bundle, userId.toString(), size, StorageQuotaConstants.RESERVED));
        });
    }

    public void uploaded(String bundle) {
        if (enabled) {
            transaction.executeWithoutResult(status -> transition(bundle,
                    StorageQuotaConstants.RESERVED, StorageQuotaConstants.UPLOADED));
        }
    }

    @Transactional
    public void activate(String bundle) {
        if (enabled) {
            transition(bundle, StorageQuotaConstants.UPLOADED, StorageQuotaConstants.ACTIVE);
        }
    }

    public boolean queueDelete(String bundle) {
        if (!enabled) {
            invalidateInventory();
            return true;
        }
        return Boolean.TRUE.equals(transaction.execute(status -> markPending(bundle) > 0));
    }

    @Transactional
    public void retire(String bundle) {
        if (enabled && bundle != null && !bundle.isBlank()) {
            markPending(bundle);
        }
    }

    private int markPending(String bundle) {
        return jdbc.update("""
                UPDATE media_storage_objects SET state = ?, cleanup_at = timezone('UTC', now())
                WHERE bundle_key = ?
                  AND NOT EXISTS (SELECT 1 FROM users WHERE avatar_object_key = ?)
                """, StorageQuotaConstants.DELETE_PENDING, bundle, bundle);
    }

    public void deleted(String key) {
        if (!enabled) {
            return;
        }
        transaction.executeWithoutResult(status -> {
            requireReady();
            var rows = jdbc.queryForList("""
                    SELECT owner_subject, byte_size FROM media_storage_objects
                    WHERE object_key = ? AND state = ? FOR UPDATE
                    """, key, StorageQuotaConstants.DELETE_PENDING);
            if (rows.isEmpty()) {
                return;
            }
            var row = rows.getFirst();
            long bytes = ((Number) row.get("byte_size")).longValue();
            jdbc.update("UPDATE media_storage_usage SET used_bytes = used_bytes - ? WHERE scope = ? AND subject = ?",
                    bytes, StorageQuotaConstants.GLOBAL, StorageQuotaConstants.ENVIRONMENT);
            jdbc.update("UPDATE media_storage_usage SET used_bytes = used_bytes - ? WHERE scope = ? AND subject = ?",
                    bytes, StorageQuotaConstants.USER, row.get("owner_subject"));
            jdbc.update("DELETE FROM media_storage_objects WHERE object_key = ?", key);
        });
    }

    public List<String> cleanupBatch(int batchSize, long graceSeconds, long retryMillis, int maxAttempts) {
        return transaction.execute(status -> {
            requireReady();
            Timestamp cutoff = Timestamp.valueOf(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(graceSeconds));
            jdbc.update("""
                    UPDATE media_storage_objects SET state = ?, cleanup_at = timezone('UTC', now())
                    WHERE object_key IN (
                        SELECT object_key FROM media_storage_objects candidate
                        WHERE state = ? AND created_at <= ? AND bundle_key IS NOT NULL
                          AND NOT EXISTS (SELECT 1 FROM users WHERE avatar_object_key = candidate.bundle_key)
                        ORDER BY created_at, object_key LIMIT ? FOR UPDATE SKIP LOCKED
                    )
                    """, StorageQuotaConstants.DELETE_PENDING,
                    StorageQuotaConstants.UPLOADED, cutoff, batchSize);
            var keys = jdbc.queryForList("""
                    SELECT object_key FROM media_storage_objects
                    WHERE state = ? AND cleanup_at <= timezone('UTC', now())
                      AND cleanup_attempts < ?
                      AND NOT EXISTS (SELECT 1 FROM users WHERE avatar_object_key = media_storage_objects.bundle_key)
                    ORDER BY cleanup_at, object_key LIMIT ? FOR UPDATE SKIP LOCKED
                    """, String.class, StorageQuotaConstants.DELETE_PENDING, maxAttempts, batchSize);
            keys.forEach(key -> jdbc.update("""
                    UPDATE media_storage_objects
                    SET cleanup_at = timezone('UTC', now()) + (? * interval '1 millisecond'),
                        cleanup_attempts = cleanup_attempts + 1
                    WHERE object_key = ?
                    """, retryMillis, key));
            return keys;
        });
    }

    private void consume(String scope, String subject, long bytes, long limit, String reason) {
        addUsage(scope, subject, 0);
        if (bytes > limit || jdbc.update("""
                UPDATE media_storage_usage SET used_bytes = used_bytes + ?
                WHERE scope = ? AND subject = ? AND used_bytes <= ?
                """, bytes, scope, subject, limit - bytes) == 0) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, reason);
        }
    }

    private void addUsage(String scope, String subject, long bytes) {
        jdbc.update("""
                INSERT INTO media_storage_usage (scope, subject, used_bytes) VALUES (?, ?, ?)
                ON CONFLICT (scope, subject) DO UPDATE SET used_bytes = media_storage_usage.used_bytes + EXCLUDED.used_bytes
                """, scope, subject, bytes);
    }

    private void transition(String bundle, String from, String to) {
        int changed = jdbc.update("UPDATE media_storage_objects SET state = ? WHERE bundle_key = ? AND state = ?",
                to, bundle, from);
        if (changed != StorageQuotaConstants.AVATAR_OBJECT_COUNT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, StorageQuotaConstants.UPLOAD_EXPIRED);
        }
    }

    private void invalidateInventory() {
        if (!invalidated) {
            transaction.executeWithoutResult(status -> jdbc.update(
                    "UPDATE media_storage_usage SET initialized = false WHERE scope = ?",
                    StorageQuotaConstants.GLOBAL));
            invalidated = true;
        }
    }

    private String avatarBundle(String key) {
        String base = key;
        for (String suffix : List.of(StorageConstants.PROFILE_AVATAR_SUFFIX, StorageConstants.SMALL_AVATAR_SUFFIX)) {
            if (base.endsWith(suffix)) {
                base = base.substring(0, base.length() - suffix.length());
                break;
            }
        }
        String prefix = (base.startsWith(StorageConstants.VERSIONED_AVATAR_DIRECTORY + StorageConstants.URL_PATH_SEPARATOR)
                ? StorageConstants.VERSIONED_AVATAR_DIRECTORY : StorageConstants.USER_AVATAR_DIRECTORY)
                + StorageConstants.URL_PATH_SEPARATOR;
        if (!base.startsWith(prefix)) {
            return null;
        }
        String[] parts = base.substring(prefix.length()).split(StorageConstants.URL_PATH_SEPARATOR);
        if (parts.length != StorageQuotaConstants.KEY_COMPONENT_COUNT) {
            return null;
        }
        try {
            if (!UUID.fromString(parts[0]).toString().equals(parts[0])) {
                return null;
            }
            int dot = parts[1].indexOf('.');
            if (dot < 0 || !UUID.fromString(parts[1].substring(0, dot)).toString().equals(parts[1].substring(0, dot))
                    || !StorageConstants.AVATAR_EXTENSIONS_BY_CONTENT_TYPE.containsValue(parts[1].substring(dot + 1))) {
                return null;
            }
            return base;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private String avatarOwner(String bundle) {
        String[] parts = bundle.split(StorageConstants.URL_PATH_SEPARATOR);
        return parts[parts.length - StorageQuotaConstants.KEY_COMPONENT_COUNT];
    }
}
