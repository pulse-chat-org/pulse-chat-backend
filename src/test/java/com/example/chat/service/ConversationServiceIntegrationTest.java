package com.example.chat.service;

import com.example.chat.repository.UserRepository;
import com.example.chat.constants.SearchConstants;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@SpringBootTest
class ConversationServiceIntegrationTest {

    @Autowired
    private ConversationService conversationService;

    @Autowired
    private UserRepository userRepository;

    @Test
    void listsConversationsForPersistedUsers() {
        userRepository.findAll().forEach(user -> assertDoesNotThrow(
                () -> conversationService.getPage(user.getFirebaseUid(), null, SearchConstants.DEFAULT_PAGE_SIZE)
        ));
    }
}
