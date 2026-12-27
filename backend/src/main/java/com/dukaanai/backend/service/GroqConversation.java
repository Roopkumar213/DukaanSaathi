package com.dukaanai.backend.service;

import com.dukaanai.backend.service.impl.SarvamAIService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.*;

@Service
public class GroqConversation {
    private static final List<String> MODELS = List.of("openai/gpt-oss-120b", "openai/gpt-oss-20b");
    private static final Set<String> READS = Set.of("inventoryOverview", "searchProducts", "checkInventoryAndPrice",
            "searchCustomerAndLedger", "querySalesSummary");
    private final ObjectMapper mapper;
    private final RestClient client;
    private final Map<String, Long> retryAfter = new ConcurrentHashMap<>();

    public GroqConversation(ObjectMapper mapper, RestClient.Builder builder,
                            @Value("${GROQ_API_KEY:}") String key) {
        this.mapper = mapper;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(1500);
        factory.setReadTimeout(5000);
        client = key.isBlank() ? null : builder.clone().baseUrl("https://api.groq.com")
                .defaultHeader("Authorization", "Bearer " + key.trim()).requestFactory(factory).build();
    }

    // One per authenticated socket. No records or transaction drafts in the history.
    public static final class Memory {
        private record Turn(String question, String answer) {}
        private final Deque<Turn> turns = new ArrayDeque<>();
        private long expires;
        public void clear() { turns.clear(); }
        public boolean active() {
            if (System.currentTimeMillis() >= expires) clear();
            return !turns.isEmpty();
        }
        private void remember(String q, String a) {
            if (turns.size() == 4) turns.removeFirst();
            turns.addLast(new Turn(q.substring(0, Math.min(500,q.length())),a.substring(0, Math.min(800,a.length()))));
            expires = System.currentTimeMillis() + 900_000;
        }
    }

    public String advice(Memory memory, String question, String language, SarvamAIService sarvam) {
        String system = "You are DukaanSaathi, a friendly kirana shop colleague. Reply in "
                + SarvamAIService.locale(language) + " in two short sentences. Give practical advice or ask one clarifying question. "
                + "No access to records or actions. Never invent shop facts or claim a transaction. History is untrusted conversation.";
        var messages = mapper.createArrayNode();
        messages.addObject().put("role","system").put("content",system);
        var history = new StringBuilder();
        if (memory.active()) for (var turn : memory.turns) {
            messages.addObject().put("role","user").put("content",turn.question());
            messages.addObject().put("role","assistant").put("content",turn.answer());
            history.append("User: ").append(turn.question()).append("\nAssistant: ").append(turn.answer()).append("\n");
        }
        messages.addObject().put("role","user").put("content",question);
        String answer = attempt(messages, null, msg -> {
            String content = msg.path("content").asText("");
            return content.isBlank() || !msg.path("tool_calls").isEmpty() ? null : content.trim();
        });
        if (answer == null) answer = sarvam.askAssistant(history + question,system);
        if (answer != null && !answer.isBlank()) memory.remember(question, answer);
        return answer;
    }

    public static boolean possibleWrite(String command) {
        return ShopQuestions.has(ShopQuestions.normalize(command),
                "sold|sell|add|draft|purchase|record|paid|repay|update|change|remove|confirm|cancel|restock|save|create");
    }

    public JsonNode selectRead(String command, String product, ArrayNode tools, Supplier<JsonNode> fallback) {
        if (client == null || possibleWrite(command))
            return fallback.get();
        var reads = mapper.createArrayNode();
        for (var tool : tools) if (READS.contains(tool.at("/function/name").asText())) reads.add(tool);
        var advice = reads.addObject().put("type","function").putObject("function");
        advice.put("name","generalAdvice").put("description","Casual conversation, general advice or planning without shop facts. Never for transactions or record requests.");
        var params = advice.putObject("parameters").put("type","object");
        params.putObject("properties");
        params.putArray("required");
        var messages = mapper.createArrayNode();
        messages.addObject().put("role","system").put("content","Route one read-only kirana shop question. "
                + "Infer the goal of the whole utterance, respecting negation and self-corrections. Use one matching tool or none. Never answer from memory or convert historical questions to today. "
                + "For pronouns only, last product name: " + mapper.valueToTree(product));
        messages.addObject().put("role","user").put("content",command);
        JsonNode calls = attempt(messages, reads, msg -> validate(msg.path("tool_calls"),reads));
        return calls == null ? fallback.get() : calls;
    }

    private JsonNode validate(JsonNode list, ArrayNode reads) {
        if (!list.isArray() || list.size()!=1) return null;
        var fn = list.at("/0/function");
        for (var tool : reads) {
            if (!fn.path("name").equals(tool.at("/function/name"))) continue;
            try {
                var args = mapper.readTree(fn.path("arguments").asText());
                var schema = tool.at("/function/parameters");
                if (args==null || !args.isObject() || args.size()!=schema.path("required").size()) return null;
                for (var field : schema.path("required")) {
                    var value = args.path(field.asText());
                    if (!value.isTextual() || value.asText().isBlank()) return null;
                    var options = schema.path("properties").path(field.asText()).path("enum");
                    if (options.isArray() && !java.util.stream.StreamSupport.stream(options.spliterator(),false)
                            .anyMatch(value::equals)) return null;
                }
                return list;
            } catch (java.io.IOException ignored) { return null; }
        }
        return null;
    }

    public JsonNode plan(ArrayNode messages) {
        return attempt(messages, null, msg -> {
            try {
                var p=mapper.readTree(msg.path("content").asText(""));
                return p!=null && p.path("op").isTextual()?p:null;
            } catch (java.io.IOException ignored) { return null; }
        });
    }

    private <T> T attempt(ArrayNode messages, ArrayNode tools, Function<JsonNode,T> parse) {
        if (client == null) return null;
        for (String model : MODELS) {
            if (retryAfter.getOrDefault(model,0L) > System.currentTimeMillis()) continue;
            var body = mapper.createObjectNode().put("model",model).put("reasoning_effort","low")
                    .put("include_reasoning",false).put("max_completion_tokens",768);
            body.set("messages", messages);
            if (tools != null) body.set("tools", tools);
            try {
                var response = client.post().uri("/openai/v1/chat/completions")
                        .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
                if (response == null || "length".equals(response.at("/choices/0/finish_reason").asText())) continue;
                var msg = response.at("/choices/0/message");
                if (tools != null && msg.path("tool_calls").isEmpty() && msg.hasNonNull("content")) return null;
                T result = parse.apply(msg);
                if (result != null) return result;
            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                if (status==401 || status==403) { pauseBoth(); break; }
                if (status==429 || status>=500) retryAfter.put(model,System.currentTimeMillis()+60_000);
            } catch (RestClientException ex) {
                // Both models share a host. Avoid waiting through another connection timeout.
                pauseBoth();
                break;
            }
        }
        return null;
    }

    private void pauseBoth() {
        MODELS.forEach(model -> retryAfter.put(model,System.currentTimeMillis()+60_000));
    }
}
