package com.example.chat.controller;

import com.example.chat.constants.ErrorCodeConstants;
import com.example.chat.dto.MediaQuotaErrorResponse;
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
        return ResponseEntity.status(exception.getStatusCode()).body(new MediaQuotaErrorResponse(
                exception.getStatusCode().value(), code, reason));
    }
}
