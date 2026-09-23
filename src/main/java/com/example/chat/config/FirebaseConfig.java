package com.example.chat.config;

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.example.chat.constants.EnvironmentConstants;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;

import io.github.cdimascio.dotenv.Dotenv;

@Configuration
public class FirebaseConfig {

    @Bean
    public FirebaseApp firebaseApp() throws IOException {
        // Prefer Application Default Credentials (set GOOGLE_APPLICATION_CREDENTIALS),
        // fall back to a local service account file named "service-account.json" in project root.
        // attempt to load from .env in resources first
        InputStream serviceAccount = null;
        String gac = null;
        try {
            Dotenv dotenv = Dotenv.configure().directory(EnvironmentConstants.RESOURCES_DIRECTORY).filename(EnvironmentConstants.ENV_FILENAME).load();
            gac = dotenv.get(EnvironmentConstants.GOOGLE_APPLICATION_CREDENTIALS);
        } catch (Exception ignored) {
        }

        if (gac == null || gac.isBlank()) {
            gac = System.getenv(EnvironmentConstants.GOOGLE_APPLICATION_CREDENTIALS);
        }

        if (gac != null && !gac.isBlank()) {
            serviceAccount = new FileInputStream(gac);
        } else {
            serviceAccount = FirebaseConfig.class.getClassLoader().getResourceAsStream("service-account.json");
        }

        if (serviceAccount != null) {
            // Read stream to validate this looks like a service account JSON
            try {
                byte[] data = serviceAccount.readAllBytes();
                String content = new String(data, StandardCharsets.UTF_8);
                if (!content.contains("\"type\"")) {
                    System.err.println("[FirebaseConfig] Credentials file does not contain a 'type' field — this looks like an Android google-services.json or another invalid file. Skipping Firebase initialization.");
                    return null;
                }

                ByteArrayInputStream credStream = new ByteArrayInputStream(data);
                FirebaseOptions options = FirebaseOptions.builder()
                        .setCredentials(GoogleCredentials.fromStream(credStream))
                        .build();
                return FirebaseApp.initializeApp(options);
            } catch (IOException e) {
                System.err.println("[FirebaseConfig] Error reading credentials: " + e.getMessage());
                return null;
            }
        }

        // Do NOT call Application Default Credentials automatically — it throws when
        // not available (e.g. local dev without env var). Instead, log a helpful
        // message and skip Firebase initialization. The app can start; endpoints
        // that require Firebase will return 503 with guidance.
        System.err.println("[FirebaseConfig] No service account found and GOOGLE_APPLICATION_CREDENTIALS is not set. Skipping Firebase initialization.");
        return null;
    }
}
