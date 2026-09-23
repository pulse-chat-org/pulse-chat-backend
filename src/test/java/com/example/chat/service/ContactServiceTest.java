package com.example.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.chat.dto.ContactResponse;
import com.example.chat.dto.ContactCreateRequest;
import com.example.chat.dto.ContactUpdateRequest;
import com.example.chat.model.Contact;
import com.example.chat.model.User;
import com.example.chat.repository.ContactRepository;

@ExtendWith(MockitoExtension.class)
class ContactServiceTest {

    @Mock
    private ContactRepository contactRepository;

    @Mock
    private UserService userService;

    private ContactService contactService;

    @BeforeEach
    void setUp() {
        contactService = new ContactService(contactRepository, userService);
    }

    @Test
    void getContactsReturnsTargetUserForOwnedContact() {
        User owner = user("owner");
        User target = user("target");
        Contact contact = contact(owner, target);
        when(userService.findByFirebaseUid(owner.getFirebaseUid())).thenReturn(Optional.of(owner));
        when(contactRepository.findByOwnerOrContactUserOrderByCreatedAtDesc(owner, owner))
                .thenReturn(List.of(contact));

        List<ContactResponse> result = contactService.getContacts(owner.getFirebaseUid());

        assertThat(result).singleElement().satisfies(response -> {
            assertThat(response.contactUserId()).isEqualTo(target.getId());
            assertThat(response.username()).isEqualTo(target.getUsername());
        });
        verify(contactRepository).findByOwnerOrContactUserOrderByCreatedAtDesc(owner, owner);
    }

    @Test
    void getContactsReturnsOwnerUserForIncomingContact() {
        User owner = user("owner");
        User target = user("target");
        Contact contact = contact(owner, target);
        when(userService.findByFirebaseUid(target.getFirebaseUid())).thenReturn(Optional.of(target));
        when(contactRepository.findByOwnerOrContactUserOrderByCreatedAtDesc(target, target))
                .thenReturn(List.of(contact));

        List<ContactResponse> result = contactService.getContacts(target.getFirebaseUid());

        assertThat(result).singleElement().satisfies(response -> {
            assertThat(response.contactUserId()).isEqualTo(owner.getId());
            assertThat(response.username()).isEqualTo(owner.getUsername());
        });
        verify(contactRepository).findByOwnerOrContactUserOrderByCreatedAtDesc(target, target);
    }

    @Test
    void addContactReturnsExistingContactForReverseDirection() {
        User owner = user("owner");
        User target = user("target");
        Contact existingContact = contact(owner, target);
        String directKey = directKey(owner, target);
        existingContact.setDirectKey(directKey);
        when(userService.findByFirebaseUid(target.getFirebaseUid())).thenReturn(Optional.of(target));
        when(userService.findById(owner.getId())).thenReturn(Optional.of(owner));
        when(contactRepository.findByDirectKey(directKey)).thenReturn(Optional.of(existingContact));

        List<ContactResponse> result = contactService.addContact(
                target.getFirebaseUid(),
                new ContactCreateRequest(List.of(owner.getId().toString()))
        );

        assertThat(result).singleElement().satisfies(response -> {
            assertThat(response.id()).isEqualTo(existingContact.getId());
            assertThat(response.contactUserId()).isEqualTo(owner.getId());
        });
        verify(contactRepository, never()).save(any(Contact.class));
    }

    @Test
    void getContactAllowsTargetUser() {
        User owner = user("owner");
        User target = user("target");
        Contact contact = contact(owner, target);
        when(userService.findByFirebaseUid(target.getFirebaseUid())).thenReturn(Optional.of(target));
        when(contactRepository.findAccessibleById(contact.getId(), target)).thenReturn(Optional.of(contact));

        ContactResponse response = contactService.getContact(target.getFirebaseUid(), contact.getId());

        assertThat(response.contactUserId()).isEqualTo(owner.getId());
        verify(contactRepository).findAccessibleById(contact.getId(), target);
    }

    @Test
    void updateContactAllowsTargetUser() {
        User owner = user("owner");
        User target = user("target");
        Contact contact = contact(owner, target);
        when(userService.findByFirebaseUid(target.getFirebaseUid())).thenReturn(Optional.of(target));
        when(contactRepository.findAccessibleById(contact.getId(), target)).thenReturn(Optional.of(contact));
        when(contactRepository.save(contact)).thenReturn(contact);

        ContactResponse response = contactService.updateContact(
                target.getFirebaseUid(),
                contact.getId(),
                new ContactUpdateRequest("Updated alias")
        );

        assertThat(contact.getAlias()).isEqualTo("Updated alias");
        assertThat(response.contactUserId()).isEqualTo(owner.getId());
        verify(contactRepository).save(contact);
    }

    @Test
    void deleteContactAllowsTargetUser() {
        User owner = user("owner");
        User target = user("target");
        Contact contact = contact(owner, target);
        when(userService.findByFirebaseUid(target.getFirebaseUid())).thenReturn(Optional.of(target));
        when(contactRepository.findAccessibleById(contact.getId(), target)).thenReturn(Optional.of(contact));

        contactService.deleteContact(target.getFirebaseUid(), contact.getId());

        verify(contactRepository).delete(contact);
    }

    private User user(String name) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFirebaseUid(name + "-firebase-uid");
        user.setUsername(name);
        user.setEmail(name + "@example.com");
        user.setFirstName(name);
        user.setLastName("User");
        return user;
    }

    private Contact contact(User owner, User target) {
        Contact contact = new Contact();
        contact.setId(UUID.randomUUID());
        contact.setOwner(owner);
        contact.setContactUser(target);
        contact.setAlias("Friend");
        contact.setCreatedAt(LocalDateTime.now());
        contact.setUpdatedAt(LocalDateTime.now());
        return contact;
    }

    private String directKey(User firstUser, User secondUser) {
        String first = firstUser.getId().toString();
        String second = secondUser.getId().toString();
        return first.compareTo(second) < 0
                ? first + ":" + second
                : second + ":" + first;
    }
}
