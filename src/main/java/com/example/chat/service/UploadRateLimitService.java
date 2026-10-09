package com.example.chat.service;

import com.example.chat.constants.UploadQuotaConstants;
import com.example.chat.constants.UploadRateLimitConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@Service
public class UploadRateLimitService {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final boolean enabled;
    private final long userLimit;
    private final long globalLimit;

    public UploadRateLimitService(JdbcTemplate jdbc, PlatformTransactionManager manager,
            @Value(UploadRateLimitConstants.ENABLED_PROPERTY) boolean enabled,
            @Value(UploadRateLimitConstants.USER_LIMIT_PROPERTY) long userLimit,
            @Value(UploadRateLimitConstants.GLOBAL_LIMIT_PROPERTY) long globalLimit) {
        if (userLimit <= 0 || globalLimit <= 0) {
            throw new IllegalArgumentException(UploadRateLimitConstants.INVALID_LIMIT);
        }
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.enabled = enabled;
        this.userLimit = userLimit;
        this.globalLimit = globalLimit;
    }

    public void reserve(UUID userId) {
        if (!enabled) {
            return;
        }
        transaction.executeWithoutResult(status -> {
            jdbc.update("""
                    INSERT INTO media_upload_rate_usage (scope, subject, window_start, used_count)
                    VALUES (?, ?, 0, 0) ON CONFLICT (scope, subject) DO NOTHING
                    """, UploadQuotaConstants.GLOBAL_SCOPE, UploadQuotaConstants.GLOBAL_SUBJECT);
            jdbc.queryForObject("""
                    SELECT subject FROM media_upload_rate_usage
                    WHERE scope = ? AND subject = ? FOR UPDATE
                    """, String.class, UploadQuotaConstants.GLOBAL_SCOPE, UploadQuotaConstants.GLOBAL_SUBJECT);
            // Read DB time after the shared lock, so queued requests use the current window.
            long now = jdbc.queryForObject("SELECT floor(extract(epoch FROM clock_timestamp()))::bigint", Long.class);
            long window = now - Math.floorMod(now, UploadRateLimitConstants.WINDOW_SECONDS);
            long retry = Math.max(UploadRateLimitConstants.MINIMUM_RETRY_SECONDS,
                    window + UploadRateLimitConstants.WINDOW_SECONDS - now);
            consume(UploadQuotaConstants.GLOBAL_SCOPE, UploadQuotaConstants.GLOBAL_SUBJECT,
                    window, globalLimit, retry, UploadRateLimitConstants.GLOBAL_LIMIT_REACHED);
            consume(UploadQuotaConstants.USER_SCOPE, userId.toString(),
                    window, userLimit, retry, UploadRateLimitConstants.USER_LIMIT_REACHED);
        });
    }

    private void consume(String scope, String subject, long window, long limit, long retry, String reason) {
        var rows = jdbc.queryForList("""
                INSERT INTO media_upload_rate_usage (scope, subject, window_start, used_count)
                VALUES (?, ?, ?, 1)
                ON CONFLICT (scope, subject) DO UPDATE
                SET window_start = EXCLUDED.window_start,
                    used_count = CASE WHEN media_upload_rate_usage.window_start = EXCLUDED.window_start
                        THEN media_upload_rate_usage.used_count + 1 ELSE 1 END
                WHERE media_upload_rate_usage.window_start <> EXCLUDED.window_start
                   OR media_upload_rate_usage.used_count < ?
                RETURNING used_count
                """, scope, subject, window, limit);
        if (rows.isEmpty()) {
            throw new MediaUploadRateLimitException(reason, retry);
        }
    }
}
