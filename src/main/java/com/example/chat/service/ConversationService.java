package com.example.chat.service;

import com.example.chat.constants.DomainConstants;
import com.example.chat.constants.ErrorMessageConstants;
import com.example.chat.constants.SearchConstants;
import com.example.chat.dto.ConversationResponse;
import com.example.chat.dto.CursorPageResponse;
import com.example.chat.dto.MessageResponse;
import com.example.chat.dto.MessageTransferSummary;
import com.example.chat.dto.SearchPageResponse;
import com.example.chat.model.*;
import com.example.chat.repository.ContactRepository;
import com.example.chat.repository.ConversationParticipantRepository;
import com.example.chat.repository.ConversationRepository;
import com.example.chat.repository.MessageRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.data.domain.PageRequest;

import java.util.List;
import java.util.Map;
import java.util.Locale;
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
    private final DeviceService deviceService;

    public ConversationService(
            ConversationRepository conversationRepository,
            ConversationParticipantRepository participantRepository,
            ContactRepository contactRepository,
            MessageRepository messageRepository,
            UserService userService,
            MessageResponseMapper messageResponseMapper,
            MessageReceiptService receiptService,
            DeviceService deviceService
    ) {
        this.conversationRepository = conversationRepository;
        this.participantRepository = participantRepository;
        this.contactRepository = contactRepository;
        this.messageRepository = messageRepository;
        this.userService = userService;
        this.messageResponseMapper = messageResponseMapper;
        this.receiptService = receiptService;
        this.deviceService = deviceService;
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
    public CursorPageResponse<ConversationResponse> getPage(
            String firebaseUid, UUID cursor, int size
    ) {
        return getPage(firebaseUid, cursor, size, false);
    }

    @Transactional(readOnly = true)
    public CursorPageResponse<ConversationResponse> getPage(
            String firebaseUid, UUID cursor, int size, boolean newer
    ) {
        User currentUser = requireUser(firebaseUid);
        Conversation cursorConversation = null;
        if (cursor != null) {
            participantRepository.findByConversationIdAndUserId(cursor, currentUser.getId())
                    .filter(participant -> participant.getLeftAt() == null)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            ErrorMessageConstants.INVALID_CONVERSATION_CURSOR));
            cursorConversation = conversationRepository.findById(cursor)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            ErrorMessageConstants.INVALID_CONVERSATION_CURSOR));
        }
        int safeSize = Math.min(Math.max(size, SearchConstants.MIN_PAGE_SIZE), SearchConstants.MAX_PAGE_SIZE);
        var page = newer && cursorConversation != null
                ? conversationRepository.findActivePreviousPage(currentUser.getId(), cursor,
                cursorConversation.getLastMessageAt(), cursorConversation.getCreatedAt(),
                PageRequest.of(SearchConstants.DEFAULT_PAGE, safeSize))
                : conversationRepository.findActivePage(
                currentUser.getId(), cursor,
                cursorConversation == null ? null : cursorConversation.getLastMessageAt(),
                cursorConversation == null ? null : cursorConversation.getCreatedAt(),
                PageRequest.of(SearchConstants.DEFAULT_PAGE, safeSize));
        var conversations = newer && cursorConversation != null ? page.getContent().reversed() : page.getContent();
        List<ConversationResponse> items = mapConversations(conversations, currentUser);
        boolean hasMore = newer && cursorConversation != null || page.hasNext();
        boolean hasPrevious = cursorConversation != null && (!newer || page.hasNext());
        return new CursorPageResponse<>(items,
                hasMore && !items.isEmpty() ? items.getLast().id() : null, hasMore,
                hasPrevious && !items.isEmpty() ? items.getFirst().id() : null, hasPrevious);
    }

    @Transactional(readOnly = true)
    public SearchPageResponse<ConversationResponse> search(
            String firebaseUid,
            String query,
            int page,
            int size
    ) {
        User currentUser = requireUser(firebaseUid);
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
        var conversationPage = conversationRepository.searchActiveByUserId(
                currentUser.getId(),
                normalizedQuery,
                PageRequest.of(safePage, safeSize)
        );
        boolean hasMore = conversationPage.hasNext();
        List<Conversation> pageItems = conversationPage.getContent();
        return new SearchPageResponse<>(
                mapConversations(pageItems, currentUser),
                hasMore ? safePage + 1 : null,
                hasMore
        );
    }

    private List<ConversationResponse> mapConversations(
            List<Conversation> conversations,
            User currentUser
    ) {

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
        Map<UUID, DeviceService.Presence> presenceByUserId = deviceService.getPresence(
                participantsByConversationId.values().stream()
                        .flatMap(List::stream)
                        .map(ConversationParticipant::getUser)
                        .map(User::getId)
                        .filter(userId -> !userId.equals(currentUser.getId()))
                        .distinct()
                        .toList()
        );

        return conversations.stream()
                .map(conversation -> toResponse(
                        conversation,
                        currentUser,
                        participantsByConversationId.getOrDefault(conversation.getId(), List.of()),
                        unreadCountsByConversationId.getOrDefault(conversation.getId(), 0L),
                        transferSummariesByMessageId,
                        presenceByUserId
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
                unreadCount,
                getPresence(otherUser)
        );
    }

    private ConversationResponse toResponse(
            Conversation conversation,
            User currentUser,
            List<ConversationParticipant> participants,
            long unreadCount,
            Map<UUID, MessageTransferSummary> transferSummariesByMessageId,
            Map<UUID, DeviceService.Presence> presenceByUserId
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
                unreadCount,
                otherUser == null ? null : presenceByUserId.get(otherUser.getId())
        );
    }

    private ConversationResponse createResponse(
            Conversation conversation,
            User otherUser,
            MessageResponse lastMessageResponse,
            long unreadCount,
            DeviceService.Presence presence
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
                presence != null && presence.online(),
                presence == null ? null : presence.lastSeenAt(),
                lastMessageResponse,
                unreadCount,
                conversation.getLastMessageAt(),
                conversation.getCreatedAt(),
                conversation.getUpdatedAt()
        );
    }

    private DeviceService.Presence getPresence(User user) {
        if (user == null) {
            return null;
        }
        return deviceService.getPresence(List.of(user.getId())).get(user.getId());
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
