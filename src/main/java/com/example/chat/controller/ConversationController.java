package com.example.chat.controller;

import com.example.chat.constants.MessageConstants;
import com.example.chat.constants.FirebaseConstants;
import com.example.chat.constants.SearchConstants;
import com.example.chat.dto.*;
import com.example.chat.service.ConversationService;
import com.example.chat.service.MessageService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/conversations")
public class ConversationController {

    private final ConversationService conversationService;
    private final MessageService messageService;

    public ConversationController(ConversationService conversationService, MessageService messageService) {
        this.conversationService = conversationService;
        this.messageService = messageService;
    }

    @GetMapping("/search")
    public ResponseEntity<SearchPageResponse<ConversationResponse>> search(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @RequestParam String q,
            @RequestParam(defaultValue = SearchConstants.DEFAULT_PAGE_TEXT) int page,
            @RequestParam(defaultValue = SearchConstants.DEFAULT_PAGE_SIZE_TEXT) int size
    ) {
        return ResponseEntity.ok(conversationService.search(firebaseUid, q, page, size));
    }

    @GetMapping
    public ResponseEntity<CursorPageResponse<ConversationResponse>> list(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = SearchConstants.DEFAULT_PAGE_SIZE_TEXT) int size,
            @RequestParam(defaultValue = SearchConstants.DEFAULT_NEWER_TEXT) boolean newer
    ) {
        return ResponseEntity.ok(conversationService.getPage(firebaseUid, cursor, size, newer));
    }

    @GetMapping("/{conversationId}")
    public ResponseEntity<ConversationResponse> getById(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID conversationId
    ) {
        return ResponseEntity.ok(conversationService.getById(firebaseUid, conversationId));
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
            @RequestParam(defaultValue = MessageConstants.DEFAULT_PAGE_SIZE_TEXT) int size,
            @RequestParam(defaultValue = MessageConstants.DEFAULT_NEWER_TEXT) boolean newer
    ) {
        return ResponseEntity.ok(messageService.getMessages(firebaseUid, conversationId, cursor, size, newer));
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
            @Valid @RequestBody ConversationReadRequest request
    ) {
        messageService.markRead(firebaseUid, conversationId, request.messageId(), request.version());
        return ResponseEntity.noContent().build();
    }
}
