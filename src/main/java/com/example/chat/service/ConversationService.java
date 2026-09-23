package com.example.chat.service;

import com.example.chat.dto.ConversationResponse;
import com.example.chat.dto.MessageResponse;
import com.example.chat.model.*;
import com.example.chat.repository.ContactRepository;
import com.example.chat.repository.ConversationParticipantRepository;
import com.example.chat.repository.ConversationRepository;
import com.example.chat.repository.MessageRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final ConversationParticipantRepository participantRepository;
    private final ContactRepository contactRepository;
    private final MessageRepository messageRepository;
    private final UserService userService;

    public ConversationService(
            ConversationRepository conversationRepository,
            ConversationParticipantRepository participantRepository,
            ContactRepository contactRepository,
            MessageRepository messageRepository,
            UserService userService
    ) {
        this.conversationRepository = conversationRepository;
        this.participantRepository = participantRepository;
        this.contactRepository = contactRepository;
        this.messageRepository = messageRepository;
        this.userService = userService;
    }

    @Transactional
    public ConversationResponse getOrCreateDirect(String firebaseUid, UUID contactId) {
        User currentUser = requireUser(firebaseUid);
        Contact contact = contactRepository.findAccessibleById(contactId, currentUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Contact not found"));
        User otherUser = contact.getOwner().getId().equals(currentUser.getId())
                ? contact.getContactUser()
                : contact.getOwner();
        String directKey = createDirectKey(currentUser.getId(), otherUser.getId());

        Conversation conversation = conversationRepository.findByDirectKey(directKey)
                .orElseGet(() -> createDirectConversation(currentUser, otherUser, directKey));
        return toResponse(conversation, currentUser);
    }

    @Transactional(readOnly = true)
    public List<ConversationResponse> list(String firebaseUid) {
        User currentUser = requireUser(firebaseUid);
        return conversationRepository.findActiveByUserId(currentUser.getId())
                .stream()
                .map(conversation -> toResponse(conversation, currentUser))
                .toList();
    }

    User requireParticipant(String firebaseUid, UUID conversationId) {
        User currentUser = requireUser(firebaseUid);
        participantRepository.findByConversationIdAndUserId(conversationId, currentUser.getId())
                .filter(participant -> participant.getLeftAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
        return currentUser;
    }

    private Conversation createDirectConversation(User currentUser, User otherUser, String directKey) {
        Conversation conversation = new Conversation();
        conversation.setType(ConversationType.DIRECT);
        conversation.setDirectKey(directKey);
        conversation.setCreatedBy(currentUser);
        Conversation saved = conversationRepository.save(conversation);

        participantRepository.save(createParticipant(saved, currentUser));
        participantRepository.save(createParticipant(saved, otherUser));
        return saved;
    }

    private ConversationParticipant createParticipant(Conversation conversation, User user) {
        ConversationParticipant participant = new ConversationParticipant();
        participant.setId(new ConversationParticipantId(conversation.getId(), user.getId()));
        participant.setConversation(conversation);
        participant.setUser(user);
        participant.setRole(ConversationParticipantRole.MEMBER);
        return participant;
    }

    private ConversationResponse toResponse(Conversation conversation, User currentUser) {
        List<ConversationParticipant> participants = participantRepository.findByConversationId(conversation.getId());
        User otherUser = participants.stream()
                .map(ConversationParticipant::getUser)
                .filter(user -> !user.getId().equals(currentUser.getId()))
                .findFirst()
                .orElse(null);
        ConversationParticipant currentParticipant = participants.stream()
                .filter(participant -> participant.getUser().getId().equals(currentUser.getId()))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Conversation not found"));
        long unreadCount = currentParticipant.getLastReadAt() == null
                ? messageRepository.countByConversationId(conversation.getId())
                : messageRepository.countByConversationIdAndCreatedAtAfter(
                        conversation.getId(), currentParticipant.getLastReadAt());
        return new ConversationResponse(
                conversation.getId(),
                conversation.getType(),
                conversation.getTitle(),
                otherUser == null ? null : otherUser.getId(),
                otherUser == null ? null : otherUser.getUsername(),
                otherUser == null ? null : otherUser.getFirstName(),
                otherUser == null ? null : otherUser.getLastName(),
                conversation.getLastMessage() == null ? null : MessageService.toResponse(conversation.getLastMessage(), currentUser),
                unreadCount,
                conversation.getLastMessageAt(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt()
        );
    }

    private User requireUser(String firebaseUid) {
        return userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }

    private String createDirectKey(UUID firstUserId, UUID secondUserId) {
        String first = firstUserId.toString();
        String second = secondUserId.toString();
        return first.compareTo(second) < 0 ? first + ":" + second : second + ":" + first;
    }
}
