package com.dukaanai.backend.service.impl;

import java.net.http.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GeminiAIServiceTest {
    @Test
    @SuppressWarnings("unchecked")
    void groundedQueriesUseHeaderAndFallbackWithoutNetwork() throws Exception {
        GeminiAIService service = new GeminiAIService();
        HttpClient client = mock(HttpClient.class);
        ReflectionTestUtils.setField(service, "httpClient", client);
        ReflectionTestUtils.setField(service, "model", "test-model");
        assertNull(service.generateGroundedResponse("Sales?", "sales", "{}", "en"));
        verifyNoInteractions(client);
        ReflectionTestUtils.setField(service, "apiKey", "test-fixture");
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(200, 429);
        when(response.body()).thenReturn("""
            {"candidates":[{"content":{"parts":[{"thought":true,"text":"skip"},{"text":"No "},{"text":"sales"}]}}]}
            """);
        when(client.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
            .thenAnswer(call -> {
                HttpRequest request = call.getArgument(0);
                assertNull(request.uri().getQuery());
                assertTrue(request.headers().firstValue("x-goog-api-key").isPresent());
                return response;
            });
        assertEquals("No sales", service.generateGroundedResponse("Sales?", "sales", "{}", "en"));
        assertNull(service.generateGroundedResponse("Sales?", "sales", "{}", "en"));
    }
}
