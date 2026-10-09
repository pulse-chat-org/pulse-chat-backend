package com.example.chat.service;

import com.example.chat.constants.UploadQuotaConstants;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

@Service
public class UploadQuotaService {
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final boolean enabled;
    private final long userDailyLimit;
    private final long globalDailyLimit;

    public UploadQuotaService(
            JdbcTemplate jdbcTemplate,
            PlatformTransactionManager transactionManager,
            @Value(UploadQuotaConstants.ENABLED_PROPERTY) boolean enabled,
            @Value(UploadQuotaConstants.USER_DAILY_LIMIT_PROPERTY) long userDailyLimit,
            @Value(UploadQuotaConstants.GLOBAL_DAILY_LIMIT_PROPERTY) long globalDailyLimit) {
        if (userDailyLimit <= 0 || globalDailyLimit <= 0) {
            throw new IllegalArgumentException(UploadQuotaConstants.INVALID_LIMIT);
        }
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.enabled = enabled;
        this.userDailyLimit = userDailyLimit;
        this.globalDailyLimit = globalDailyLimit;
    }

    public void reserve(UUID userId) {
        if (!enabled) {
            return;
        }
        Date day = Date.valueOf(LocalDate.now(UploadQuotaConstants.DAY_ZONE));
        transactionTemplate.executeWithoutResult(status -> {
            consume(day, UploadQuotaConstants.GLOBAL_SCOPE, UploadQuotaConstants.GLOBAL_SUBJECT,
                    globalDailyLimit, UploadQuotaConstants.GLOBAL_LIMIT_REACHED);
            consume(day, UploadQuotaConstants.USER_SCOPE, userId.toString(),
                    userDailyLimit, UploadQuotaConstants.USER_LIMIT_REACHED);
        });
    }

    private void consume(Date day, String scope, String subject, long limit, String reason) {
        var rows = jdbcTemplate.queryForList("""
                INSERT INTO media_upload_quota_usage (quota_date, scope, subject, used_count)
                VALUES (?, ?, ?, 1)
                ON CONFLICT (quota_date, scope, subject)
                DO UPDATE SET used_count = media_upload_quota_usage.used_count + 1
                WHERE media_upload_quota_usage.used_count < ?
                RETURNING used_count
                """, day, scope, subject, limit);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, reason);
        }
    }
}
