package com.dukaanai.backend.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class SarvamAIServiceTest {
    @Test
    void simpleSalesPreserveSpokenCustomerAndLeavePaymentOpen() throws Exception {
        var mapper = new ObjectMapper();
        var service = new SarvamAIService(mapper, RestClient.builder(), "", "unused");
        for (String text : java.util.List.of("I sold 1 kilogram of rice to Suresh.",
                "Sold one kg rice to Suresh", "I sold 1kg rice to Suresh")) {
            var call = service.selectTool(text, mapper.createArrayNode()).at("/0/function");
            assertEquals("calculateSale", call.path("name").asText());
            var args = mapper.readTree(call.path("arguments").asText());
            assertEquals("Suresh", args.path("customerName").asText());
            assertEquals("rice", args.at("/items/0/productName").asText());
            assertEquals(1, args.at("/items/0/quantity").asInt());
            assertFalse(args.has("paymentMode"));
        }
    }

    @Test
    void sendsChatAndSpeechUsingServerHeadersOnly() {
        AtomicInteger calls = new AtomicInteger();
        var builder = RestClient.builder().requestInterceptor((request, body, execution) -> {
            assertEquals("api.sarvam.ai", request.getURI().getHost());
            assertNull(request.getURI().getQuery());
            assertEquals("fixture", request.getHeaders().getFirst("api-subscription-key"));
            String payload = new String(body, StandardCharsets.ISO_8859_1);
            assertFalse(payload.contains("fixture"));
            int n = calls.getAndIncrement();
            String result = switch (request.getURI().getPath()) {
                case "/speech-to-text" -> {
                    assertTrue(payload.contains("RIFF") && payload.contains("WAVE") && payload.contains("saaras:v4"));
                    assertTrue(payload.contains("en-IN") && payload.contains("keyterms") && payload.contains("rice"));
                    assertTrue(payload.contains("codemix"));
                    assertFalse(payload.contains("minimum stock") || payload.contains("pending payments"));
                    yield "{\"transcript\":\"Rice?\"}";
                }
                case "/text-to-speech" -> {
                    assertTrue(payload.contains("te-IN") && payload.contains("bulbul:v3"));
                    yield "{\"audios\":[\"sample\"]}";
                }
                case "/v2/chat/completions" -> {
                    assertTrue(payload.contains("\"sarvam-105b\""));
                    assertTrue(payload.contains("reasoning_effort"));
                    yield "{\"choices\":[{\"message\":{\"content\":\"No sales\"}}]}";
                }
                default -> throw new AssertionError();
            };
            var response = new MockClientHttpResponse(result.getBytes(StandardCharsets.UTF_8),
                    n == 3 ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return response;
        });
        var service = new SarvamAIService(new ObjectMapper(), builder, "fixture", "sarvam-105b-conversations");
        assertEquals("Rice?", service.transcribe(new byte[3200], "en"));
        assertEquals("sample", service.synthesize("Rice", "te"));
        assertEquals("No sales", service.generateGroundedResponse("Sales?", "sales", "{}", "en"));
        assertNull(service.generateGroundedResponse("Sales?", "sales", "{}", "en"));
    }

    @Test void rejectWrongScriptsAndFragments() {
        assertTrue(SarvamAIService.validScript("బియ్యం price ఎంత","te"));
        assertTrue(SarvamAIService.validScript("दाम कितना","hi"));
        assertFalse(SarvamAIService.validScript("دکان","te"));
        assertFalse(SarvamAIService.validScript("₹250","hi"));
    }
    @Test void missingAudioRetriesOnlySpeechOnce() {
        var calls=new AtomicInteger();
        var builder=RestClient.builder().requestInterceptor((request,body,execution)->{
            assertEquals("/text-to-speech",request.getURI().getPath());
            String content=calls.incrementAndGet()==2 ? "{\"audios\":[\"voice\"]}" : "{\"audios\":[]}";
            var response=new MockClientHttpResponse(content.getBytes(StandardCharsets.UTF_8),HttpStatus.OK);
            response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
            return response;
        });
        var service=new SarvamAIService(new ObjectMapper(),builder,"fixture","unused");
        assertEquals("voice",service.synthesize("hello","en"));
        assertEquals("",service.synthesize("hello","en"));
        assertEquals(4,calls.get());
    }
}
