package com.dukaanai.backend.controller;

import com.dukaanai.backend.dto.AiDtos.*;
import com.dukaanai.backend.security.UserPrincipal;
import com.dukaanai.backend.service.AIService;
import com.dukaanai.backend.service.AiQueryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.time.LocalDate;
import com.dukaanai.backend.service.ConversationHistory;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
public class AIController {

    private final AIService aiService;
    private final ConversationHistory history;

    @GetMapping("/history")
    public ConversationHistory.Page history(@AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(name = "date", required = false)
            @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE)
            LocalDate date, @RequestParam(name = "before", required = false) String before) {
        return history.read(principal.getShopId(), principal.getId(), date, before);
    }

    private final AiQueryService aiQueryService;

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> invalidSale(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", ex.getMessage()));
    }

    @ExceptionHandler({org.springframework.web.client.RestClientException.class, IllegalStateException.class})
    public ResponseEntity<Map<String, String>> unavailable() {
        return ResponseEntity.status(503).body(Map.of("message", "Sarvam is unavailable. Please try again."));
    }

    @PostMapping("/parse-sale")
    public ResponseEntity<NaturalSaleParseResponse> parseNaturalSale(@AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody NaturalSaleParseRequest req) {
        return ResponseEntity.ok(aiQueryService.parseSale(principal.getShopId(), req.getText()));
    }

    @PostMapping("/query")
    public ResponseEntity<AiQueryResponse> executeAiQuery(@AuthenticationPrincipal UserPrincipal principal,
                                                         @Valid @RequestBody AiQueryRequest req) {
        var response = aiQueryService.executeQuery(principal.getShopId(), req.getQuestion(), req.getLanguage());
        if (!"CREATE_SALE".equals(response.getQueryType()))
            response.setTurn(history.save(principal.getShopId(), principal.getId(), req.getQuestion(), response.getReply(), false));
        return ResponseEntity.ok(response);
    }

    @PostMapping("/ask")
    public ResponseEntity<Map<String, String>> askAssistant(@RequestBody Map<String, String> body) {
        String prompt = body.getOrDefault("prompt", body.getOrDefault("question", ""));
        String systemInstruction = "You are DukaanAI, a helpful, intelligent digital assistant for Kirana store shopkeepers in India.";
        String reply = aiService.askAssistant(prompt, systemInstruction);
        return ResponseEntity.ok(Map.of("reply", reply));
    }
}
