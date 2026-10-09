package com.example.chat.controller;

import com.example.chat.constants.ErrorCodeConstants;
import com.example.chat.dto.MediaQuotaErrorResponse;
import com.example.chat.service.MediaUploadRateLimitException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice(assignableTypes = UserController.class)
public class MediaQuotaExceptionHandler {
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<MediaQuotaErrorResponse> handleQuota(ResponseStatusException exception) {
        String reason = exception.getReason();
        String code = reason == null ? null : ErrorCodeConstants.MEDIA_QUOTA_CODES.get(reason);
        if (exception.getStatusCode().value() != HttpStatus.TOO_MANY_REQUESTS.value() || code == null) {
            throw exception;
        }
        var response = ResponseEntity.status(exception.getStatusCode());
        if (exception instanceof MediaUploadRateLimitException rateLimit) {
            response.header(HttpHeaders.RETRY_AFTER, Long.toString(rateLimit.getRetryAfterSeconds()));
        }
        return response.body(new MediaQuotaErrorResponse(
                exception.getStatusCode().value(), code, reason));
    }
}
