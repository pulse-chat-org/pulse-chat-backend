package com.example.chat.controller;

import com.example.chat.constants.ApiPathConstants;
import com.example.chat.constants.FirebaseConstants;
import com.example.chat.dto.*;
import com.example.chat.service.ConversationService;
import com.example.chat.service.MessageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(ApiPathConstants.CONVERSATIONS)
public class ConversationController {

    private final ConversationService conversationService;
    private final MessageService messageService;

    public ConversationController(ConversationService conversationService, MessageService messageService) {
        this.conversationService = conversationService;
        this.messageService = messageService;
    }

    @GetMapping
    public ResponseEntity<List<ConversationResponse>> list(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid
    ) {
        return ResponseEntity.ok(conversationService.list(firebaseUid));
    }

    @PostMapping("/direct/{contactId}")
    public ResponseEntity<ConversationResponse> getOrCreateDirect(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID contactId
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(conversationService.getOrCreateDirect(firebaseUid, contactId));
    }

    @GetMapping("/{conversationId}/messages")
    public ResponseEntity<MessagePageResponse> getMessages(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID conversationId,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = "30") int size
    ) {
        return ResponseEntity.ok(messageService.getMessages(firebaseUid, conversationId, cursor, size));
    }

    @PostMapping("/{conversationId}/messages")
    public ResponseEntity<MessageResponse> createMessage(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID conversationId,
            @Valid @RequestBody MessageCreateRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(messageService.create(firebaseUid, conversationId, request));
    }

    @PostMapping("/{conversationId}/read")
    public ResponseEntity<Void> markRead(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID conversationId,
            @RequestParam UUID messageId
    ) {
        messageService.markRead(firebaseUid, conversationId, messageId);
        return ResponseEntity.noContent().build();
    }
}
