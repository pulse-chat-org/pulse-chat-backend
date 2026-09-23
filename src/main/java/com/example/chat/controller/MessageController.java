package com.example.chat.controller;

import com.example.chat.constants.ApiPathConstants;
import com.example.chat.constants.FirebaseConstants;
import com.example.chat.dto.MessageResponse;
import com.example.chat.dto.MessageUpdateRequest;
import com.example.chat.service.MessageService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping(ApiPathConstants.MESSAGES)
public class MessageController {

    private final MessageService messageService;

    public MessageController(MessageService messageService) {
        this.messageService = messageService;
    }

    @PatchMapping("/{messageId}")
    public ResponseEntity<MessageResponse> update(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID messageId,
            @Valid @RequestBody MessageUpdateRequest request
    ) {
        return ResponseEntity.ok(messageService.update(firebaseUid, messageId, request));
    }

    @DeleteMapping("/{messageId}")
    public ResponseEntity<Void> delete(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID messageId
    ) {
        messageService.delete(firebaseUid, messageId);
        return ResponseEntity.noContent().build();
    }
}
