package com.example.chat.service;

import com.example.chat.constants.DomainConstants;
import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.dto.ConversationResponse;
import com.example.chat.dto.MessageResponse;
import com.example.chat.dto.MessageTransferSummary;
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
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final ConversationParticipantRepository participantRepository;
    private final ContactRepository contactRepository;
    private final MessageRepository messageRepository;
    private final UserService userService;
    private final MessageResponseMapper messageResponseMapper;
    private final MessageReceiptService receiptService;

    public ConversationService(
            ConversationRepository conversationRepository,
            ConversationParticipantRepository participantRepository,
            ContactRepository contactRepository,
            MessageRepository messageRepository,
            UserService userService,
            MessageResponseMapper messageResponseMapper,
            MessageReceiptService receiptService
    ) {
        this.conversationRepository = conversationRepository;
        this.participantRepository = participantRepository;
        this.contactRepository = contactRepository;
        this.messageRepository = messageRepository;
        this.userService = userService;
        this.messageResponseMapper = messageResponseMapper;
        this.receiptService = receiptService;
    }

    @Transactional
    public ConversationResponse getOrCreateDirect(String firebaseUid, UUID contactId) {
        User currentUser = requireUser(firebaseUid);
        Contact contact = contactRepository.findAccessibleById(contactId, currentUser)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONTACT_NOT_FOUND));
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
        List<Conversation> conversations = conversationRepository.findActiveByUserId(currentUser.getId());

        if (conversations.isEmpty()) {
            return List.of();
        }

        List<UUID> conversationIds = conversations.stream()
                .map(Conversation::getId)
                .toList();
        Map<UUID, List<ConversationParticipant>> participantsByConversationId = participantRepository
                .findActiveByConversationIds(conversationIds)
                .stream()
                .collect(Collectors.groupingBy(participant -> participant.getConversation().getId()));
        Map<UUID, Long> unreadCountsByConversationId = participantRepository
                .findUnreadCounts(currentUser.getId(), conversationIds)
                .stream()
                .collect(Collectors.toMap(
                        ConversationParticipantRepository.ConversationUnreadCount::getConversationId,
                        ConversationParticipantRepository.ConversationUnreadCount::getUnreadCount
                ));
        List<Message> outgoingLastMessages = conversations.stream()
                .map(Conversation::getLastMessage)
                .filter(message -> message != null && message.getSender().getId().equals(currentUser.getId()))
                .toList();
        Map<UUID, MessageTransferSummary> transferSummariesByMessageId = receiptService
                .getSummaries(outgoingLastMessages);

        return conversations.stream()
                .map(conversation -> toResponse(
                        conversation,
                        currentUser,
                        participantsByConversationId.getOrDefault(conversation.getId(), List.of()),
                        unreadCountsByConversationId.getOrDefault(conversation.getId(), 0L),
                        transferSummariesByMessageId
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public ConversationResponse getById(String firebaseUid, UUID conversationId) {
        User currentUser = requireParticipant(firebaseUid, conversationId);
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONVERSATION_NOT_FOUND));
        return toResponse(conversation, currentUser);
    }

    User requireParticipant(String firebaseUid, UUID conversationId) {
        User currentUser = requireUser(firebaseUid);
        participantRepository.findByConversationIdAndUserId(conversationId, currentUser.getId())
                .filter(participant -> participant.getLeftAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONVERSATION_NOT_FOUND));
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
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        ErrorMessageConstants.CONVERSATION_NOT_FOUND));
        long unreadCount = currentParticipant.getLastReadAt() == null
                ? messageRepository.countByConversationId(conversation.getId())
                : messageRepository.countByConversationIdAndCreatedAtAfter(
                        conversation.getId(), currentParticipant.getLastReadAt());
        MessageResponse lastMessageResponse = conversation.getLastMessage() == null
                ? null
                : messageResponseMapper.toResponse(conversation.getLastMessage(), currentUser);

        return createResponse(
                conversation,
                otherUser,
                lastMessageResponse,
                unreadCount
        );
    }

    private ConversationResponse toResponse(
            Conversation conversation,
            User currentUser,
            List<ConversationParticipant> participants,
            long unreadCount,
            Map<UUID, MessageTransferSummary> transferSummariesByMessageId
    ) {
        User otherUser = participants.stream()
                .map(ConversationParticipant::getUser)
                .filter(user -> !user.getId().equals(currentUser.getId()))
                .findFirst()
                .orElse(null);
        Message lastMessage = conversation.getLastMessage();
        MessageResponse lastMessageResponse = lastMessage == null
                ? null
                : messageResponseMapper.toResponse(
                        lastMessage,
                        currentUser,
                        transferSummariesByMessageId.get(lastMessage.getId())
                );

        return createResponse(
                conversation,
                otherUser,
                lastMessageResponse,
                unreadCount
        );
    }

    private ConversationResponse createResponse(
            Conversation conversation,
            User otherUser,
            MessageResponse lastMessageResponse,
            long unreadCount
    ) {
        return new ConversationResponse(
                conversation.getId(),
                conversation.getType(),
                conversation.getTitle(),
                otherUser == null ? null : otherUser.getId(),
                otherUser == null ? null : otherUser.getUsername(),
                otherUser == null ? null : otherUser.getFirstName(),
                otherUser == null ? null : otherUser.getLastName(),
                otherUser == null ? null : userService.createAvatarUrl(otherUser),
                lastMessageResponse,
                unreadCount,
                conversation.getLastMessageAt(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt()
        );
    }

    private User requireUser(String firebaseUid) {
        return userService.findByFirebaseUid(firebaseUid)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        ErrorMessageConstants.USER_NOT_FOUND));
    }

    private String createDirectKey(UUID firstUserId, UUID secondUserId) {
        String first = firstUserId.toString();
        String second = secondUserId.toString();
        return first.compareTo(second) < 0
                ? first + DomainConstants.DIRECT_KEY_SEPARATOR + second
                : second + DomainConstants.DIRECT_KEY_SEPARATOR + first;
    }
}
