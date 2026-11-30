package com.belmonte.viajes_service.config;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FirebaseAdminConfiguration {
    private static final Logger log = LoggerFactory.getLogger(FirebaseAdminConfiguration.class);
    private static final String APP_NAME = "belmonte-viajes-service";

    public FirebaseAdminConfiguration(@Value("${firebase.credentials-path:}") String credentialsPath) {
        if (!credentialsFileExists(credentialsPath)) {
            log.info("FCM deshabilitado: no se encontro FIREBASE_CREDENTIALS_PATH");
        }
    }

    @Bean(destroyMethod = "delete")
    @Conditional(FirebaseCredentialsFileCondition.class)
    public FirebaseApp firebaseApp(
            @Value("${firebase.credentials-path}") String credentialsPath) throws IOException {
        FirebaseOptions options;
        try (InputStream credentials = Files.newInputStream(Path.of(credentialsPath))) {
            options = FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(credentials))
                    .build();
        }
        return FirebaseApp.initializeApp(options, APP_NAME);
    }

    @Bean
    @Conditional(FirebaseCredentialsFileCondition.class)
    public FirebaseMessaging firebaseMessaging(FirebaseApp firebaseApp) {
        return FirebaseMessaging.getInstance(firebaseApp);
    }

    private static boolean credentialsFileExists(String credentialsPath) {
        if (credentialsPath == null || credentialsPath.isBlank()) {
            return false;
        }
        try {
            return Files.isRegularFile(Path.of(credentialsPath));
        } catch (InvalidPathException exception) {
            return false;
        }
    }
}
