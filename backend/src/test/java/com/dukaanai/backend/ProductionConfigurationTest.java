package com.dukaanai.backend;

import com.dukaanai.backend.config.ProductionConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class ProductionConfigurationTest {
    private MockEnvironment configured() {
        return new MockEnvironment().withProperty("SPRING_DATASOURCE_URL", "jdbc:mysql://localhost/test")
                .withProperty("SPRING_DATASOURCE_USERNAME", "test")
                .withProperty("SPRING_DATASOURCE_PASSWORD", "test")
                .withProperty("JWT_SECRET", "x".repeat(32))
                .withProperty("UPI_WEBHOOK_SECRET", "test")
                .withProperty("dukaanai.ai.provider", "mock")
                .withProperty("dukaanai.payment.verification-provider", "manual");
    }

    @ParameterizedTest
    @ValueSource(strings = {"JWT_SECRET", "SPRING_DATASOURCE_URL", "SPRING_DATASOURCE_USERNAME",
            "SPRING_DATASOURCE_PASSWORD", "UPI_WEBHOOK_SECRET"})
    void rejectsBlankRequiredSetting(String key) {
        assertThrows(IllegalStateException.class, () -> new ProductionConfiguration(configured().withProperty(key, " ")));
    }

    @Test
    void geminiRequiresKey() {
        var env = configured().withProperty("dukaanai.ai.provider", "gemini");
        assertThrows(IllegalStateException.class, () -> new ProductionConfiguration(env));
        env.setProperty("AI_API_KEY", "test-key");
        assertDoesNotThrow(() -> new ProductionConfiguration(env));
    }
}
