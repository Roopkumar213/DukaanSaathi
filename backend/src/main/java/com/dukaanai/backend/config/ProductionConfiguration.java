package com.dukaanai.backend.config;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

@Configuration
@Profile("prod")
public class ProductionConfiguration {
    public ProductionConfiguration(Environment env) {
        if (Arrays.stream(env.getActiveProfiles()).anyMatch(p -> !p.equals("prod"))) {
            throw new IllegalStateException("Use prod as the sole active profile");
        }
        if (!required(env, "SPRING_DATASOURCE_URL").startsWith("jdbc:mysql:")) {
            throw new IllegalStateException("Production requires a MySQL datasource");
        }
        required(env, "SPRING_DATASOURCE_USERNAME");
        required(env, "SPRING_DATASOURCE_PASSWORD");
        required(env, "UPI_WEBHOOK_SECRET");
        if (required(env, "JWT_SECRET").getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET requires at least 32 bytes");
        }
        String ai = env.getRequiredProperty("dukaanai.ai.provider");
        if ("gemini".equals(ai)) {
            required(env, "AI_API_KEY");
        } else if (!"mock".equals(ai)) {
            throw new IllegalStateException("Unsupported AI provider");
        }
        if (!Set.of("manual", "upi", "upi_provider", "unavailable")
                .contains(env.getRequiredProperty("dukaanai.payment.verification-provider"))) {
            throw new IllegalStateException("Unsupported payment provider");
        }
    }

    private static String required(Environment env, String key) {
        String value = env.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Production requires " + key);
        }
        return value;
    }
}
