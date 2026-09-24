package com.example.chat.service;

import com.example.chat.constants.DomainConstants;
import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.dto.ContactCreateRequest;
import com.example.chat.dto.ContactResponse;
import com.example.chat.dto.ContactUpdateRequest;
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

@Service
public class ContactService {

    private final ContactRepository contactRepository;
    private final UserService userService;

    public ContactService(ContactRepository contactRepository, UserService userService) {
        this.contactRepository = contactRepository;
        this.userService = userService;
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
                    responses.add(toResponse(saved));
                }
            } catch (IllegalArgumentException e) {
                // Skip invalid UUID format
                continue;
            }
        }
        
        return responses;
    }

    @Transactional(readOnly = true)
    public List<ContactResponse> getContacts(String firebaseUid) {
        User currentUser = userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
        return contactRepository.findByOwnerOrContactUserOrderByCreatedAtDesc(currentUser, currentUser)
                .stream()
                .map(contact -> toResponse(contact, currentUser))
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

    private ContactResponse toResponse(Contact contact) {
        return toResponse(contact, contact.getOwner());
    }

    private ContactResponse toResponse(Contact contact, User currentUser) {
        User target = contact.getOwner().getId().equals(currentUser.getId())
                ? contact.getContactUser()
                : contact.getOwner();
        return new ContactResponse(
                contact.getId(),
                target.getId(),
                target.getUsername(),
                target.getEmail(),
                target.getFirstName(),
                target.getLastName(),
                userService.createAvatarUrl(target),
                contact.getAlias(),
                contact.getCreatedAt(),
                contact.getUpdatedAt()
        );
    }

    private String createDirectKey(UUID firstUserId, UUID secondUserId) {
        String first = firstUserId.toString();
        String second = secondUserId.toString();
        return first.compareTo(second) < 0
                ? first + DomainConstants.DIRECT_KEY_SEPARATOR + second
                : second + DomainConstants.DIRECT_KEY_SEPARATOR + first;
    }
}
