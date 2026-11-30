package com.belmonte.viajes_service.config;

import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

public class FirebaseCredentialsFileCondition implements Condition {
    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        String path = context.getEnvironment().getProperty("firebase.credentials-path");
        if (path == null || path.isBlank()) {
            return false;
        }
        try {
            return Files.isRegularFile(Path.of(path));
        } catch (InvalidPathException exception) {
            return false;
        }
    }
}
