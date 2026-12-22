package com.dukaanai.backend.websocket;

import com.dukaanai.backend.dto.ProductDtos.ProductRequest;
import com.dukaanai.backend.entity.Shop;
import com.dukaanai.backend.entity.User;
import com.dukaanai.backend.repository.SaleRepository;
import com.dukaanai.backend.repository.ShopRepository;
import com.dukaanai.backend.repository.UserRepository;
import com.dukaanai.backend.security.JwtTokenProvider;
import com.dukaanai.backend.security.UserPrincipal;
import com.dukaanai.backend.service.AIService;
import com.dukaanai.backend.service.AiQueryService;
import com.dukaanai.backend.service.InventoryService;
import com.dukaanai.backend.service.VoiceBusinessTools;
import com.dukaanai.backend.websocket.VoiceSessionHandler.ClientSessionContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.WebSocket;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("dev")
@Transactional
class VoiceSessionHandlerTest {

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private VoiceBusinessTools voiceBusinessTools;

    @Autowired
    private AIService aiService;

    @Autowired
    private AiQueryService aiQueryService;

    @Autowired
    private GeminiLiveToolRegistry geminiLiveToolRegistry;

    @Autowired
    private GeminiToolDispatcher geminiToolDispatcher;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private SaleRepository saleRepository;

    private VoiceSessionHandler handler;
    private Shop shop;
    private User owner;

    @BeforeEach
    void setUp() {
        handler = new VoiceSessionHandler(
                jwtTokenProvider,
                voiceBusinessTools,
                aiService,
                aiQueryService,
                geminiLiveToolRegistry,
                geminiToolDispatcher,
                objectMapper
        );
        // Execute tool calls synchronously inside unit tests for deterministic assertions
        handler.setToolExecutor(Runnable::run);
        handler.configureGeminiSettings("gemini", "", "gemini-2.0-flash-exp");

        owner = userRepository.save(User.builder()
                .email("ws-owner-" + System.nanoTime() + "@dukaansaathi.test")
                .password("hashed")
                .fullName("Lakshmi Rao")
                .build());

        shop = shopRepository.save(Shop.builder()
                .name("Lakshmi Kirana")
                .owner(owner)
                .build());

        inventoryService.createProduct(shop.getId(), ProductRequest.builder()
                .name("Rice")
                .category("Grains")
                .quantity(new BigDecimal("25.00"))
                .unit("kg")
                .price(new BigDecimal("170.00"))
                .minStock(new BigDecimal("5.00"))
                .build());
    }

    @Test
    void setupPayloadIncludesAllSixFunctionDeclarationsAndShopVocabulary() {
        ClientSessionContext ctx = new ClientSessionContext();
        ctx.shopId = shop.getId();
        ctx.userId = owner.getId();
        ctx.merchantName = owner.getFullName();
        ctx.vocabulary = voiceBusinessTools.getShopContextVocabulary(shop.getId());

        JsonNode setup = handler.buildGeminiLiveSetupPayload(ctx);
        JsonNode setupObj = setup.path("setup");
        assertEquals("models/gemini-2.0-flash-exp", setupObj.path("model").asText());
        assertEquals("AUDIO", setupObj.path("generationConfig").path("responseModalities").get(0).asText());

        String sysText = setupObj.path("systemInstruction").path("parts").get(0).path("text").asText();
        assertTrue(sysText.contains("Lakshmi Kirana"));
        assertTrue(sysText.contains("Rice"));

        JsonNode declarations = setupObj.path("tools").get(0).path("functionDeclarations");
        assertEquals(6, declarations.size());
    }

    @Test
    void endToEndGeminiLiveToolCallsCheckInventoryAndExecuteSaleConfirmationLifecycle() throws Exception {
        WebSocketSession frontendSession = mock(WebSocketSession.class);
        when(frontendSession.getId()).thenReturn("fe-sess-1");
        when(frontendSession.isOpen()).thenReturn(true);

        WebSocket geminiSocket = mock(WebSocket.class);
        when(geminiSocket.sendText(anyString(), anyBoolean()))
                .thenReturn(CompletableFuture.completedFuture(geminiSocket));

        ClientSessionContext ctx = new ClientSessionContext();
        ctx.shopId = shop.getId();
        ctx.userId = owner.getId();
        ctx.merchantName = owner.getFullName();
        ctx.webSocketSession = frontendSession;
        ctx.geminiLiveSocket = geminiSocket;
        ctx.lastTranscript = "Sell 2 kg rice to Ramesh";

        // 1. Gemini invokes checkInventoryAndPrice("Rice")
        String checkInventoryMsg = """
                {
                  "toolCall": {
                    "functionCalls": [
                      { "id": "gc-1", "name": "checkInventoryAndPrice", "args": { "productName": "Rice" } }
                    ]
                  }
                }
                """;
        handler.handleGeminiLiveResponse(ctx, checkInventoryMsg);

        ArgumentCaptor<CharSequence> geminiOutCaptor = ArgumentCaptor.forClass(CharSequence.class);
        verify(geminiSocket, times(1)).sendText(geminiOutCaptor.capture(), eq(true));
        JsonNode invToolResp = objectMapper.readTree(geminiOutCaptor.getValue().toString());
        JsonNode invFnResp = invToolResp.path("toolResponse").path("functionResponses").get(0);
        assertEquals("gc-1", invFnResp.path("id").asText());
        assertEquals(25, invFnResp.path("response").path("availableStock").asInt());
        assertEquals(170, invFnResp.path("response").path("unitPrice").asInt());

        // 2. Gemini invokes calculateSale -> must create draft & emit confirmation_card, NOT commit sale yet
        String calcSaleMsg = """
                {
                  "toolCall": {
                    "functionCalls": [
                      {
                        "id": "gc-2",
                        "name": "calculateSale",
                        "args": {
                          "customerName": "Ramesh",
                          "paymentMode": "CASH", "claimedAmount": 340,
                          "items": [ { "productName": "Rice", "quantity": 2, "unit": "kg" } ]
                        }
                      }
                    ]
                  }
                }
                """;
        handler.handleGeminiLiveResponse(ctx, calcSaleMsg);

        assertEquals(0, saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).size(),
                "calculateSale must NOT commit a sale before merchant confirmation");

        verify(geminiSocket, times(2)).sendText(geminiOutCaptor.capture(), eq(true));
        JsonNode calcToolResp = objectMapper.readTree(geminiOutCaptor.getValue().toString())
                .path("toolResponse").path("functionResponses").get(0).path("response");
        String draftId = calcToolResp.path("draftId").asText();
        assertFalse(draftId.isBlank());
        assertEquals(340.00, calcToolResp.path("totalAmount").asDouble(), 0.01);
        assertTrue(ctx.awaitingConfirmation);

        ArgumentCaptor<TextMessage> feCaptor = ArgumentCaptor.forClass(TextMessage.class);
        verify(frontendSession, atLeast(2)).sendMessage(feCaptor.capture());
        List<TextMessage> feMessages = feCaptor.getAllValues();
        assertTrue(feMessages.stream().anyMatch(m -> m.getPayload().contains("\"type\":\"confirmation_card\"")
                && m.getPayload().contains(draftId)));

        // 3. Gemini invokes finalizeSale after explicit confirmation
        String finalizeMsg = """
                {
                  "toolCall": {
                    "functionCalls": [
                      { "id": "gc-3", "name": "finalizeSale", "args": { "draftId": "%s" } }
                    ]
                  }
                }
                """.formatted(draftId);
        handler.handleGeminiLiveResponse(ctx, finalizeMsg);

        verify(geminiSocket, times(3)).sendText(geminiOutCaptor.capture(), eq(true));
        JsonNode finToolResp = objectMapper.readTree(geminiOutCaptor.getValue().toString())
                .path("toolResponse").path("functionResponses").get(0).path("response");
        assertTrue(finToolResp.path("success").asBoolean());
        assertEquals("CONFIRMED", finToolResp.path("transactionStatus").asText());
        assertEquals(1, saleRepository.findByShopIdOrderByCreatedAtDesc(shop.getId()).size());
        assertFalse(ctx.awaitingConfirmation);

        verify(frontendSession, atLeast(3)).sendMessage(feCaptor.capture());
        assertTrue(feCaptor.getAllValues().stream().anyMatch(m -> m.getPayload().contains("\"type\":\"sale_finalized\"")));
    }

    @Test
    void offlineTextQueryUsesAuthoritativeInventoryWithoutHardcodedItems() throws Exception {
        String token = jwtTokenProvider.generateToken(UserPrincipal.create(owner, shop));
        WebSocketSession feSession = mock(WebSocketSession.class);
        when(feSession.getId()).thenReturn("fe-offline-1");
        when(feSession.getUri()).thenReturn(URI.create("ws://localhost:8080/ws/voice-assistant?token=" + token));
        when(feSession.isOpen()).thenReturn(true);

        handler.afterConnectionEstablished(feSession);
        handler.handleTextMessage(feSession, new TextMessage("{\"type\":\"text_query\",\"text\":\"How much sugar is left?\",\"language\":\"en\"}"));

        ArgumentCaptor<TextMessage> captor = ArgumentCaptor.forClass(TextMessage.class);
        verify(feSession, atLeast(3)).sendMessage(captor.capture());
        boolean mentionsSugarNotAvailable = captor.getAllValues().stream()
                .map(TextMessage::getPayload)
                .anyMatch(p -> p.contains("\"type\":\"reply\"") && p.toLowerCase().contains("sugar")
                        && p.toLowerCase().contains("not currently available"));
        assertTrue(mentionsSugarNotAvailable, "Should report Sugar missing instead of hardcoded Rice");
    }
}
