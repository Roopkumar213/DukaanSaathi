package com.dukaanai.backend.service;

import com.dukaanai.backend.service.impl.SarvamAIService;
import com.dukaanai.backend.websocket.SarvamToolRegistry;
import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.*;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.web.client.RestClient;
import java.util.*;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GroqConversationTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final SarvamAIService sarvam = mock(SarvamAIService.class);
    private final GroqConversation.Memory memory = new GroqConversation.Memory();
    private final List<JsonNode> sent = new ArrayList<>();
    private final Queue<Object> replies = new ArrayDeque<>();
    private final GroqConversation groq = new GroqConversation(mapper,RestClient.builder()
            .requestInterceptor((request,body,execution) -> {
                assertEquals("https://api.groq.com/openai/v1/chat/completions",request.getURI().toString());
                assertEquals("Bearer fixture",request.getHeaders().getFirst("Authorization"));
                assertNull(request.getHeaders().getFirst("api-subscription-key"));
                var payload=mapper.readTree(body);
                assertFalse(payload.toString().contains("fixture"));
                sent.add(payload);
                Object reply=replies.remove();
                if (reply instanceof java.io.IOException e) throw e;
                if (reply instanceof HttpStatus code) return new MockClientHttpResponse(new byte[0],code);
                var response = new MockClientHttpResponse(("{\"choices\":[{\"message\":"+reply+"}]}")
                        .getBytes(StandardCharsets.UTF_8),HttpStatus.OK);
                response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
                return response;
            }),"fixture");

    @Test void memoryIsBoundedAndSessionLocal() {
        for (int i=0;i<6;i++) {
            replies.add("{\"content\":\"Try a smaller display\"}");
            groq.advice(memory,"idea "+i,"te",sarvam);
        }
        assertEquals("openai/gpt-oss-120b",sent.getFirst().path("model").asText());
        assertEquals(10,sent.getLast().path("messages").size());
        assertEquals("idea 1",sent.getLast().at("/messages/1/content").asText());
        assertTrue(sent.getLast().at("/messages/0/content").asText().contains("te-IN"));
        replies.add("{\"content\":\"Hi\"}");
        groq.advice(new GroqConversation.Memory(),"hello","en",sarvam);
        assertEquals(2,sent.getLast().path("messages").size());
        memory.clear();
        assertFalse(memory.active());
        verifyNoInteractions(sarvam);
    }

    @Test void rateLimitTriesSmallerModelThenSarvamAndPauses() {
        replies.add(HttpStatus.TOO_MANY_REQUESTS);
        replies.add("{\"content\":\"Offer bundles\"}");
        assertEquals("Offer bundles",groq.advice(memory,"suggest ideas","en",sarvam));
        assertEquals("openai/gpt-oss-20b",sent.getLast().path("model").asText());
        replies.add(HttpStatus.SERVICE_UNAVAILABLE);
        when(sarvam.askAssistant(contains("Offer bundles"),anyString())).thenReturn("Try two items");
        assertEquals("Try two items",groq.advice(memory,"explain","en",sarvam));
        groq.advice(memory,"why","en",sarvam);
        assertEquals(3,sent.size());
    }

    @Test void networkTimeoutSkipsSecondNetworkWait() {
        replies.add(new java.net.SocketTimeoutException());
        when(sarvam.askAssistant(anyString(),anyString())).thenReturn("fallback");
        assertEquals("fallback",groq.advice(memory,"help","en",sarvam));
        assertEquals(1,sent.size());
    }

    @Test void missingKeyAndAuthFailureKeepSarvamAvailable() {
        when(sarvam.askAssistant(anyString(),anyString())).thenReturn("fallback");
        assertEquals("fallback",new GroqConversation(mapper,RestClient.builder()," ")
                .advice(memory,"help","en",sarvam));
        replies.add(HttpStatus.UNAUTHORIZED);
        assertEquals("fallback",groq.advice(memory,"help","en",sarvam));
        assertEquals(1,sent.size());
    }

    private String call(String name,String args) {
        var message=mapper.createObjectNode();
        message.putArray("tool_calls").addObject().put("id","one").putObject("function")
                .put("name",name).put("arguments",args);
        return message.toString();
    }

    @Test void inventoryViewsAreConstrainedToReadOnlyChoices() {
        var tools = new SarvamToolRegistry(mapper).buildToolsArray();
        var fallback = mapper.createArrayNode();
        replies.add(call("inventoryOverview", "{\"view\":\"CURRENT\"}"));
        assertEquals("inventoryOverview", groq.selectRead("What have we got left on the shelves?", null, tools, () -> fallback)
                .at("/0/function/name").asText());
        replies.add(call("inventoryOverview", "{\"view\":\"DELETE\"}"));
        replies.add(call("inventoryOverview", "{\"view\":\"UNKNOWN\"}"));
        assertSame(fallback, groq.selectRead("What remains?", null, tools, () -> fallback));
    }

    @Test void onlyValidatedReadCallsPassAndWritesBypassGroq() {
        var tools=new SarvamToolRegistry(mapper).buildToolsArray();
        var fallback=mapper.createArrayNode();
        assertSame(fallback,groq.selectRead("Sold rice to Ram",null,tools,()->fallback));
        assertTrue(sent.isEmpty());
        replies.add(call("calculateSale","{}"));
        replies.add(call("checkInventoryAndPrice","bad json"));
        assertSame(fallback,groq.selectRead("rice stock?",null,tools,()->fallback));
        assertFalse(sent.getFirst().path("tools").toString().contains("calculateSale"));
        assertFalse(sent.getFirst().path("tools").toString().contains("prepareStock"));
        replies.add(call("generalAdvice","{}"));
        assertEquals("generalAdvice",groq.selectRead("Any tips?",null,tools,()->fallback)
                .at("/0/function/name").asText());
        replies.add(call("checkInventoryAndPrice","{\"productName\":\"Rice\"}"));
        assertEquals("checkInventoryAndPrice",groq.selectRead("rice stock?",null,tools,()->fallback)
                .at("/0/function/name").asText());
    }
}
