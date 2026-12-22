package com.dukaanai.backend.websocket;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GeminiLiveToolRegistryTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final GeminiLiveToolRegistry registry = new GeminiLiveToolRegistry(objectMapper);

    @Test
    void buildToolsArrayIncludesAllSixFunctionDeclarationsWithSchemas() {
        ArrayNode tools = registry.buildToolsArray();
        assertEquals(1, tools.size());

        JsonNode declarations = tools.get(0).path("functionDeclarations");
        assertTrue(declarations.isArray());
        assertEquals(6, declarations.size());

        Map<String, JsonNode> byName = new HashMap<>();
        for (JsonNode fn : declarations) {
            byName.put(fn.path("name").asText(), fn);
            assertFalse(fn.path("description").asText("").isBlank(), "Every tool needs a description");
            assertEquals("object", fn.path("parameters").path("type").asText());
        }

        assertTrue(byName.containsKey("searchProducts"));
        assertTrue(byName.containsKey("checkInventoryAndPrice"));
        assertTrue(byName.containsKey("searchCustomerAndLedger"));
        assertTrue(byName.containsKey("calculateSale"));
        assertTrue(byName.containsKey("finalizeSale"));
        assertTrue(byName.containsKey("querySalesSummary"));

        // Verify calculateSale nested items schema
        JsonNode calcParams = byName.get("calculateSale").path("parameters");
        JsonNode itemsProp = calcParams.path("properties").path("items");
        assertEquals("array", itemsProp.path("type").asText());
        assertEquals("string", itemsProp.path("items").path("properties").path("productName").path("type").asText());
        assertEquals("number", itemsProp.path("items").path("properties").path("quantity").path("type").asText());
        assertEquals("string", calcParams.path("properties").path("customerName").path("type").asText());

        // Verify querySalesSummary period parameter
        JsonNode summaryParams = byName.get("querySalesSummary").path("parameters");
        assertEquals("string", summaryParams.path("properties").path("period").path("type").asText());
    }
}
