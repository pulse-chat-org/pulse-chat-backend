package com.example.chat.service;

import com.example.chat.constants.DomainConstants;
import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.constants.SearchConstants;
import com.example.chat.dto.ContactCreateRequest;
import com.example.chat.dto.ContactResponse;
import com.example.chat.dto.ContactRecommendationResponse;
import com.example.chat.dto.ContactRelationshipResponse;
import com.example.chat.dto.ContactUpdateRequest;
import com.example.chat.dto.SearchPageResponse;
import com.example.chat.dto.CursorPageResponse;
import com.example.chat.model.Contact;
import com.example.chat.model.User;
import com.example.chat.repository.ContactRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Map;
import java.util.Locale;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import com.example.chat.constants.PresenceConstants;

@Service
public class ContactService {

    private final ContactRepository contactRepository;
    private final UserService userService;
    private final DeviceService deviceService;

    public ContactService(
            ContactRepository contactRepository,
            UserService userService,
            DeviceService deviceService
    ) {
        this.contactRepository = contactRepository;
        this.userService = userService;
        this.deviceService = deviceService;
    }

    @Transactional
    public List<ContactResponse> addContact(String firebaseUid, ContactCreateRequest request) {
        if (request == null || request.userIds() == null || request.userIds().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Contact payload with userIds is required");
        }

        User owner = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));

        List<ContactResponse> responses = new ArrayList<>();
        
        for (String userIdStr : request.userIds()) {
            try {
                UUID userId = UUID.fromString(userIdStr);
                User contactUser = userService.findById(userId)
                        .orElse(null);
                
                if (contactUser == null) {
                    continue; // Skip invalid users
                }
                
                if (contactUser.getId().equals(owner.getId())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot add yourself as a contact");
                }

                String directKey = createDirectKey(owner.getId(), contactUser.getId());
                Optional<Contact> existing = contactRepository.findByDirectKey(directKey);
                if (existing.isPresent()) {
                    responses.add(toResponse(existing.get(), owner));
                } else {
                    Contact contact = new Contact();
                    contact.setOwner(owner);
                    contact.setContactUser(contactUser);
                    contact.setDirectKey(directKey);
                    Contact saved = contactRepository.save(contact);
                    responses.add(toResponse(saved, owner));
                }
            } catch (IllegalArgumentException e) {
                // Skip invalid UUID format
                continue;
            }
        }
        
        return responses;
    }

    @Transactional(readOnly = true)
    public ContactRelationshipResponse getRelationship(
            String firebaseUid,
            UUID targetUserId
    ) {
        User currentUser = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
        if (currentUser.getId().equals(targetUserId)) {
            return new ContactRelationshipResponse(null);
        }

        ContactResponse contact = contactRepository.findRelationship(
                        currentUser.getId(),
                        targetUserId
                )
                .map(value -> toResponse(value, currentUser))
                .orElse(null);
        return new ContactRelationshipResponse(contact);
    }

    @Transactional(readOnly = true)
    public CursorPageResponse<ContactResponse> getPage(String firebaseUid, UUID cursor, int size) {
        return getPage(firebaseUid, cursor, size, false);
    }

    @Transactional(readOnly = true)
    public CursorPageResponse<ContactResponse> getPage(String firebaseUid, UUID cursor, int size, boolean newer) {
        User currentUser = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
        Contact cursorContact = cursor == null ? null : contactRepository
                .findAccessibleById(cursor, currentUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        ErrorMessageConstants.INVALID_CONTACT_CURSOR));
        int safeSize = Math.min(Math.max(size, SearchConstants.MIN_PAGE_SIZE), SearchConstants.MAX_PAGE_SIZE);
        var page = newer && cursorContact != null
                ? contactRepository.findAccessiblePreviousPage(currentUser, cursor, cursorContact.getCreatedAt(),
                PageRequest.of(SearchConstants.DEFAULT_PAGE, safeSize))
                : contactRepository.findAccessiblePage(
                currentUser, cursor, cursorContact == null ? null : cursorContact.getCreatedAt(),
                PageRequest.of(SearchConstants.DEFAULT_PAGE, safeSize));
        var contacts = newer && cursorContact != null ? page.getContent().reversed() : page.getContent();
        Map<UUID, DeviceService.Presence> presence = deviceService.getPresence(
                contacts.stream().map(contact -> getTarget(contact, currentUser).getId()).toList());
        List<ContactResponse> items = contacts.stream()
                .map(contact -> toResponse(contact, currentUser, presence)).toList();
        boolean hasMore = newer && cursorContact != null || page.hasNext();
        boolean hasPrevious = cursorContact != null && (!newer || page.hasNext());
        return new CursorPageResponse<>(items,
                hasMore && !items.isEmpty() ? items.getLast().id() : null, hasMore,
                hasPrevious && !items.isEmpty() ? items.getFirst().id() : null, hasPrevious);
    }

    @Transactional(readOnly = true)
    public SearchPageResponse<ContactResponse> search(
            String firebaseUid,
            String query,
            int page,
            int size
    ) {
        User currentUser = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
        int safePage = Math.max(page, SearchConstants.DEFAULT_PAGE);
        int safeSize = Math.min(
                Math.max(size, SearchConstants.MIN_PAGE_SIZE),
                SearchConstants.MAX_PAGE_SIZE
        );
        String strippedQuery = query.strip();
        if (strippedQuery.isEmpty()) {
            return new SearchPageResponse<>(List.of(), null, false);
        }
        String normalizedQuery = SearchConstants.LIKE_WILDCARD
                + strippedQuery.toLowerCase(Locale.ROOT)
                + SearchConstants.LIKE_WILDCARD;
        var contactPage = contactRepository.searchAccessibleContacts(
                currentUser,
                normalizedQuery,
                PageRequest.of(safePage, safeSize)
        );
        boolean hasMore = contactPage.hasNext();
        List<Contact> pageItems = contactPage.getContent();
        Map<UUID, DeviceService.Presence> presenceByUserId = deviceService.getPresence(
                pageItems.stream()
                        .map(contact -> getTarget(contact, currentUser).getId())
                        .toList()
        );
        List<ContactResponse> items = pageItems.stream()
                .map(contact -> toResponse(contact, currentUser, presenceByUserId))
                .toList();
        return new SearchPageResponse<>(items, hasMore ? safePage + 1 : null, hasMore);
    }

    @Transactional(readOnly = true)
    public List<ContactRecommendationResponse> getRecommendations(String firebaseUid) {
        User currentUser = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
        List<User> recommendations = userService.findFriendRecommendations(
                currentUser,
                PageRequest.of(0, PresenceConstants.RECOMMENDED_FRIEND_LIMIT)
        );
        Map<UUID, DeviceService.Presence> presenceByUserId = deviceService.getPresence(
                recommendations.stream().map(User::getId).toList()
        );

        return recommendations.stream()
                .map(user -> {
                    DeviceService.Presence presence = presenceByUserId.get(user.getId());
                    return new ContactRecommendationResponse(
                            user.getId(),
                            user.getUsername(),
                            user.getFirstName(),
                            user.getLastName(),
                            userService.createAvatarUrl(user),
                            presence != null && presence.online(),
                            presence == null ? null : presence.lastSeenAt()
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public ContactResponse getContact(String firebaseUid, UUID contactId) {
        User currentUser = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
        Contact contact = contactRepository.findAccessibleById(contactId, currentUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONTACT_NOT_FOUND));
        return toResponse(contact, currentUser);
    }

    @Transactional
    public ContactResponse updateContact(String firebaseUid, UUID contactId, ContactUpdateRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Update payload is required");
        }

        User currentUser = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
        Contact contact = contactRepository.findAccessibleById(contactId, currentUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONTACT_NOT_FOUND));

        contact.setAlias(request.alias());
        return toResponse(contactRepository.save(contact), currentUser);
    }

    @Transactional
    public void deleteContact(String firebaseUid, UUID contactId) {
        User currentUser = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
        Contact contact = contactRepository.findAccessibleById(contactId, currentUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONTACT_NOT_FOUND));
        contactRepository.delete(contact);
    }

    private ContactResponse toResponse(Contact contact, User currentUser) {
        return toResponse(contact, currentUser, deviceService.getPresence(
                List.of(getTarget(contact, currentUser).getId())
        ));
    }

    private ContactResponse toResponse(
            Contact contact,
            User currentUser,
            Map<UUID, DeviceService.Presence> presenceByUserId
    ) {
        User target = getTarget(contact, currentUser);
        DeviceService.Presence presence = presenceByUserId.get(target.getId());
        return new ContactResponse(
                contact.getId(),
                target.getId(),
                target.getUsername(),
                target.getEmail(),
                target.getFirstName(),
                target.getLastName(),
                userService.createAvatarUrl(target),
                contact.getAlias(),
                presence != null && presence.online(),
                presence == null ? null : presence.lastSeenAt(),
                contact.getCreatedAt(),
                contact.getUpdatedAt()
        );
    }

    private User getTarget(Contact contact, User currentUser) {
        return contact.getOwner().getId().equals(currentUser.getId())
                ? contact.getContactUser()
                : contact.getOwner();
    }

    private String createDirectKey(UUID firstUserId, UUID secondUserId) {
        String first = firstUserId.toString();
        String second = secondUserId.toString();
        return first.compareTo(second) < 0
                ? first + DomainConstants.DIRECT_KEY_SEPARATOR + second
                : second + DomainConstants.DIRECT_KEY_SEPARATOR + first;
    }
}
