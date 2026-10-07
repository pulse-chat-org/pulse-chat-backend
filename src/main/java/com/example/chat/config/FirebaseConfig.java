package com.example.chat.config;

import com.example.chat.notification.FirebasePushNotificationGateway;
import com.example.chat.notification.PushNotificationGateway;
import com.example.chat.constants.FirebaseConstants;
import java.util.concurrent.TimeUnit;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

import java.io.IOException;
import java.io.InputStream;

@Configuration
public class FirebaseConfig {

    @Bean
    public FirebaseApp firebaseApp(
            @Value("${firebase.admin.credentials-path}") String credentialsPath,
            ResourceLoader resourceLoader
    ) throws IOException {
        if (!FirebaseApp.getApps().isEmpty()) {
            return FirebaseApp.getInstance();
        }
        Resource credentialsResource = credentialsPath.startsWith("classpath:") || credentialsPath.startsWith("file:")
                ? resourceLoader.getResource(credentialsPath)
                : resourceLoader.getResource("file:" + credentialsPath);
        try (InputStream credentials = credentialsResource.getInputStream()) {
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(credentials))
                    .setConnectTimeout((int) TimeUnit.SECONDS.toMillis(FirebaseConstants.REST_TIMEOUT_SECONDS))
                    .setReadTimeout((int) TimeUnit.SECONDS.toMillis(FirebaseConstants.REST_TIMEOUT_SECONDS))
                    .build();
            return FirebaseApp.initializeApp(options);
        }
    }

    @Bean
    public FirebaseMessaging firebaseMessaging(FirebaseApp firebaseApp) {
        return FirebaseMessaging.getInstance(firebaseApp);
    }

    @Bean
    public PushNotificationGateway firebasePushNotificationGateway(FirebaseMessaging firebaseMessaging) {
        return new FirebasePushNotificationGateway(firebaseMessaging);
    }
}
