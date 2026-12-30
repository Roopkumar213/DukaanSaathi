package com.dukaanai.backend.service;

import com.dukaanai.backend.service.impl.VoiceDeadline;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Service
final class ReadPlanRecovery {
    private final List<Provider> providers;
    private final ObjectMapper mapper;

    ReadPlanRecovery(ObjectMapper mapper, RestClient.Builder builder,
                     @Value("${GROQ_API_KEY:}") String groq,
                     @Value("${GEMINI_API_KEY:}") String gemini,
                     @Value("${GEMINI_MODEL:gemini-3.1-flash-lite}") String model) {
        this.mapper = mapper;
        providers = List.of(
            new Provider(builder, groq, "https://api.groq.com/openai/v1", "openai/gpt-oss-120b"),
            new Provider(builder, gemini, "https://generativelanguage.googleapis.com/v1beta/openai", model));
    }

    JsonNode recover(JsonNode input, String instructions, Function<String,JsonNode> validate) {
        if (!"none".equals(input.path("pending").asText())) return null;
        // Only the question and language leave the primary service. No catalog, history or draft.
        var question = Map.of("current",input.path("current").asText(),"language",input.path("language").asText("en"));
        var messages = List.of(Map.of("role","system","content",instructions + """
            Recovery mode. Only select a read or clarify. Never draft, confirm, cancel or claim a change.
            Do not use previous subjects. If context is missing, ask for it. Return one JSON object.
            """), Map.of("role","user","content",mapper.valueToTree(question).toString()));
        for (var provider : providers) {
            if (provider.client == null || provider.retryAt > System.currentTimeMillis()) continue;
            try {
                var body = Map.of("model",provider.model,"messages",messages,"temperature",0.1,
                        "response_format",Map.of("type","json_object"));
                JsonNode response = VoiceDeadline.call("/chat/completions", () -> provider.client.post()
                        .uri("/chat/completions").body(body).retrieve().body(JsonNode.class));
                if (response == null || !"stop".equals(response.at("/choices/0/finish_reason").asText())) continue;
                var plan = validate.apply(response.at("/choices/0/message/content").asText(""));
                if (plan != null) return plan;
            } catch (RestClientException unavailable) {
                provider.retryAt = System.currentTimeMillis() + 60_000;
            }
        }
        return null;
    }

    private static final class Provider {
        final RestClient client;
        final String model;
        volatile long retryAt;
        Provider(RestClient.Builder builder, String key, String url, String model) {
            this.model = model;
            var factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(1000);
            factory.setReadTimeout(3500);
            client = key.isBlank() ? null : builder.clone().baseUrl(url).requestFactory(factory)
                    .defaultHeader("Authorization","Bearer " + key.strip()).build();
        }
    }
}
