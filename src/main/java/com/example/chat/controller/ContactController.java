package com.example.chat.controller;

import com.example.chat.dto.ContactCreateRequest;
import com.example.chat.dto.ContactResponse;
import com.example.chat.dto.ContactUpdateRequest;
import com.example.chat.dto.ContactRecommendationResponse;
import com.example.chat.dto.ContactRelationshipResponse;
import com.example.chat.constants.FirebaseConstants;
import com.example.chat.constants.ResponseFieldConstants;
import com.example.chat.constants.SearchConstants;
import com.example.chat.dto.SearchPageResponse;
import com.example.chat.dto.CursorPageResponse;
import com.example.chat.service.ContactService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/contacts")
public class ContactController {

    private final ContactService contactService;

    public ContactController(ContactService contactService) {
        this.contactService = contactService;
    }

    @GetMapping("/recommendations")
    public ResponseEntity<List<ContactRecommendationResponse>> recommendations(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid
    ) {
        return ResponseEntity.ok(contactService.getRecommendations(firebaseUid));
    }

    @GetMapping
    public ResponseEntity<CursorPageResponse<ContactResponse>> list(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @RequestParam(required = false) UUID cursor,
            @RequestParam(defaultValue = SearchConstants.DEFAULT_PAGE_SIZE_TEXT) int size,
            @RequestParam(defaultValue = SearchConstants.DEFAULT_NEWER_TEXT) boolean newer
    ) {
        return ResponseEntity.ok(contactService.getPage(firebaseUid, cursor, size, newer));
    }

    @GetMapping("/relationship/{userId}")
    public ResponseEntity<ContactRelationshipResponse> relationship(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID userId
    ) {
        return ResponseEntity.ok(contactService.getRelationship(firebaseUid, userId));
    }

    @GetMapping("/search")
    public ResponseEntity<SearchPageResponse<ContactResponse>> search(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @RequestParam String q,
            @RequestParam(defaultValue = SearchConstants.DEFAULT_PAGE_TEXT) int page,
            @RequestParam(defaultValue = SearchConstants.DEFAULT_PAGE_SIZE_TEXT) int size
    ) {
        return ResponseEntity.ok(contactService.search(firebaseUid, q, page, size));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ContactResponse> getById(@RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid, @PathVariable UUID id) {
        return ResponseEntity.ok(contactService.getContact(firebaseUid, id));
    }

    @PostMapping
    public ResponseEntity<List<ContactResponse>> create(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @Valid @RequestBody ContactCreateRequest request) {
        List<ContactResponse> response = contactService.addContact(firebaseUid, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PutMapping("/{id}")
    public ResponseEntity<ContactResponse> update(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID id,
            @Valid @RequestBody ContactUpdateRequest request) {
        return ResponseEntity.ok(contactService.updateContact(firebaseUid, id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(
            @RequestAttribute(FirebaseConstants.UID_REQUEST_ATTRIBUTE) String firebaseUid,
            @PathVariable UUID id) {
        contactService.deleteContact(firebaseUid, id);
        return ResponseEntity.ok(Map.of(ResponseFieldConstants.MESSAGE, "Contact deleted successfully"));
    }
}
