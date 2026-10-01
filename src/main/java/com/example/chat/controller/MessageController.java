package com.example.chat.controller;

import com.example.chat.constants.FirebaseConstants;
import com.example.chat.dto.MessageResponse;
import com.example.chat.dto.MessageDeliveredRequest;
import com.example.chat.dto.MessageUpdateRequest;
import com.example.chat.service.MessageService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/messages")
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
    public ResponseEntity<MessageResponse> delete(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID messageId
    ) {
        return ResponseEntity.ok(messageService.delete(firebaseUid, messageId));
    }

    @PostMapping("/{messageId}/delivered")
    public ResponseEntity<Void> markDelivered(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID messageId,
            @Valid @RequestBody MessageDeliveredRequest request
    ) {
        messageService.markDelivered(firebaseUid, messageId, request.version());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/deliveries/catch-up")
    public ResponseEntity<Void> catchUpDelivered(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE)
            String firebaseUid
    ) {
        messageService.catchUpDelivered(firebaseUid);
        return ResponseEntity.noContent().build();
    }
}
