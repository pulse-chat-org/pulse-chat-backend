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
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.SliceImpl;
import com.example.chat.constants.SearchConstants;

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

    @Mock
    private DeviceService deviceService;

    private ContactService contactService;

    @BeforeEach
    void setUp() {
        contactService = new ContactService(contactRepository, userService, deviceService);
    }

    @Test
    void getContactsReturnsTargetUserForOwnedContact() {
        User owner = user("owner");
        User target = user("target");
        Contact contact = contact(owner, target);
        when(userService.findByFirebaseUid(owner.getFirebaseUid())).thenReturn(Optional.of(owner));
        var pageable = PageRequest.of(SearchConstants.DEFAULT_PAGE, SearchConstants.DEFAULT_PAGE_SIZE);
        when(contactRepository.findAccessiblePage(owner, null, null, pageable))
                .thenReturn(new SliceImpl<>(List.of(contact), pageable, false));

        List<ContactResponse> result = contactService.getPage(owner.getFirebaseUid(), null, SearchConstants.DEFAULT_PAGE_SIZE).items();

        assertThat(result).singleElement().satisfies(response -> {
            assertThat(response.contactUserId()).isEqualTo(target.getId());
            assertThat(response.username()).isEqualTo(target.getUsername());
        });
        verify(contactRepository).findAccessiblePage(owner, null, null, pageable);
    }

    @Test
    void getContactsReturnsOwnerUserForIncomingContact() {
        User owner = user("owner");
        User target = user("target");
        Contact contact = contact(owner, target);
        when(userService.findByFirebaseUid(target.getFirebaseUid())).thenReturn(Optional.of(target));
        var pageable = PageRequest.of(SearchConstants.DEFAULT_PAGE, SearchConstants.DEFAULT_PAGE_SIZE);
        when(contactRepository.findAccessiblePage(target, null, null, pageable))
                .thenReturn(new SliceImpl<>(List.of(contact), pageable, false));

        List<ContactResponse> result = contactService.getPage(target.getFirebaseUid(), null, SearchConstants.DEFAULT_PAGE_SIZE).items();

        assertThat(result).singleElement().satisfies(response -> {
            assertThat(response.contactUserId()).isEqualTo(owner.getId());
            assertThat(response.username()).isEqualTo(owner.getUsername());
        });
        verify(contactRepository).findAccessiblePage(target, null, null, pageable);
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
