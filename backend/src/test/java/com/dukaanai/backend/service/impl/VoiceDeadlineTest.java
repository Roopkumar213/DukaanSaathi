package com.dukaanai.backend.service.impl;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import static org.junit.jupiter.api.Assertions.*;

class VoiceDeadlineTest {
    @Test void stalledProviderIsCancelledAndRetriesShareBudget() throws Exception {
        var interrupted = new CountDownLatch(1);
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            try (var ignored = new VoiceDeadline(300)) {
                assertThrows(ResourceAccessException.class, () ->
                    VoiceDeadline.call("/speech-to-text", () -> {
                        try { Thread.sleep(30000); }
                        catch (InterruptedException e) { interrupted.countDown(); }
                        return "late transcript";
                    }));
                assertThrows(ResourceAccessException.class, () ->
                    VoiceDeadline.call("/v2/chat/completions", () -> fail("expired request was dispatched")));
            }
            assertTrue(interrupted.await(1,TimeUnit.SECONDS));
            assertEquals("ok",VoiceDeadline.call("/v2/chat/completions", () -> "ok"));
        });
    }

    @Test void providerFailuresRemainDistinguishable() {
        var failure = new IllegalArgumentException("invalid");
        try (var ignored = VoiceDeadline.start()) {
            assertSame(failure,assertThrows(IllegalArgumentException.class,
                    () -> VoiceDeadline.call("/text-to-speech", () -> {throw failure;})));
        }
    }
}
