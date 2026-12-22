package com.dukaanai.backend.websocket;

import com.dukaanai.backend.dto.ProductDtos.ProductDto;
import com.dukaanai.backend.service.VoiceBusinessTools;
import com.dukaanai.backend.service.VoiceBusinessTools.ToolExecutionResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.*;

/**
 * Parses Gemini Live `toolCall` payloads, validates arguments, dispatches to {@link VoiceBusinessTools}
 * under the authenticated shop context, and formats Gemini Live `toolResponse` and frontend events.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class GeminiToolDispatcher {

    private static final Set<String> ALLOWED_PAYMENT_MODES = Set.of("CASH", "UPI", "KHATA", "CREDIT", "SPLIT");

    private final VoiceBusinessTools voiceBusinessTools;
    private final ObjectMapper objectMapper;

    @Getter
    @Builder
    public static class DispatchResult {
        private final ObjectNode geminiToolResponse;
        private final List<ObjectNode> frontendEvents;
    }

    public DispatchResult dispatchToolCalls(
            String shopId,
            String userId,
            JsonNode toolCallNode,
            String spokenTranscript) {

        ObjectNode toolResponseRoot = objectMapper.createObjectNode();
        ObjectNode toolResponseObj = toolResponseRoot.putObject("toolResponse");
        ArrayNode functionResponses = toolResponseObj.putArray("functionResponses");
        List<ObjectNode> frontendEvents = new ArrayList<>();

        if (shopId == null || shopId.trim().isEmpty()) {
            log.error("Attempted tool dispatch without authenticated shopId");
            frontendEvents.add(buildFrontendError("UNAUTHORIZED", "Authenticated shop context is missing."));
            return DispatchResult.builder()
                    .geminiToolResponse(toolResponseRoot)
                    .frontendEvents(frontendEvents)
                    .build();
        }

        if (toolCallNode == null || !toolCallNode.has("functionCalls") || !toolCallNode.get("functionCalls").isArray()) {
            log.warn("Malformed Gemini toolCall payload: missing functionCalls array");
            frontendEvents.add(buildFrontendError("MALFORMED_TOOL_CALL", "Received malformed tool call from AI assistant."));
            return DispatchResult.builder()
                    .geminiToolResponse(toolResponseRoot)
                    .frontendEvents(frontendEvents)
                    .build();
        }

        JsonNode functionCalls = toolCallNode.get("functionCalls");
        for (JsonNode fc : functionCalls) {
            if (fc == null || !fc.isObject()) {
                log.warn("Skipping non-object functionCall entry in Gemini toolCall");
                continue;
            }

            String callId = fc.path("id").asText("").trim();
            String toolName = fc.path("name").asText("").trim();
            JsonNode argsNode = fc.get("args");

            if (callId.isEmpty()) {
                log.warn("Received Gemini functionCall without id for tool '{}'", toolName);
            }

            SingleCallOutcome outcome = executeSingleCall(shopId, userId, toolName, argsNode, spokenTranscript);

            ObjectNode fnResp = functionResponses.addObject();
            fnResp.put("id", callId);
            fnResp.put("name", toolName);
            fnResp.set("response", outcome.geminiResponse);

            frontendEvents.addAll(outcome.frontendEvents);
        }

        return DispatchResult.builder()
                .geminiToolResponse(toolResponseRoot)
                .frontendEvents(frontendEvents)
                .build();
    }

    private static class SingleCallOutcome {
        final ObjectNode geminiResponse;
        final List<ObjectNode> frontendEvents;

        SingleCallOutcome(ObjectNode geminiResponse, List<ObjectNode> frontendEvents) {
            this.geminiResponse = geminiResponse;
            this.frontendEvents = frontendEvents;
        }
    }

    private SingleCallOutcome executeSingleCall(
            String shopId,
            String userId,
            String toolName,
            JsonNode argsNode,
            String spokenTranscript) {

        if (toolName.isEmpty()) {
            return errorOutcome("UNKNOWN_FUNCTION", "Function name is missing.");
        }

        if (argsNode != null && !argsNode.isNull() && !argsNode.isObject()) {
            return errorOutcome("INVALID_ARGUMENTS", "Function arguments must be a JSON object.");
        }
        ObjectNode args = (argsNode != null && argsNode.isObject())
                ? (ObjectNode) argsNode
                : objectMapper.createObjectNode();

        try {
            return switch (toolName) {
                case GeminiLiveToolRegistry.FN_SEARCH_PRODUCTS -> handleSearchProducts(shopId, args);
                case GeminiLiveToolRegistry.FN_CHECK_INVENTORY_AND_PRICE -> handleCheckInventoryAndPrice(shopId, args);
                case GeminiLiveToolRegistry.FN_SEARCH_CUSTOMER_AND_LEDGER -> handleSearchCustomerAndLedger(shopId, args);
                case GeminiLiveToolRegistry.FN_CALCULATE_SALE -> handleCalculateSale(shopId, args, spokenTranscript);
                case GeminiLiveToolRegistry.FN_FINALIZE_SALE -> handleFinalizeSale(shopId, userId, args);
                case GeminiLiveToolRegistry.FN_QUERY_SALES_SUMMARY -> handleQuerySalesSummary(shopId, args);
                default -> {
                    log.warn("Rejected unknown Gemini function call: {}", toolName);
                    yield errorOutcome("UNKNOWN_FUNCTION", "Unsupported function '" + toolName + "'.");
                }
            };
        } catch (Exception ex) {
            log.error("Unexpected error executing Gemini tool '{}': {}", toolName, ex.getMessage(), ex);
            return errorOutcome("TOOL_EXECUTION_ERROR", "Unable to complete shop operation due to an internal error.");
        }
    }

    private SingleCallOutcome handleSearchProducts(String shopId, ObjectNode args) {
        if (!args.has("query") || args.get("query").isNull()) {
            return errorOutcome("MISSING_ARGUMENT", "Missing required argument 'query'.");
        }
        if (!args.get("query").isTextual()) {
            return errorOutcome("INVALID_ARGUMENT_TYPE", "Argument 'query' must be a string.");
        }

        String query = args.get("query").asText();
        ToolExecutionResult res = voiceBusinessTools.searchProducts(shopId, query);
        if (!res.isSuccess()) {
            return toolFailureOutcome(res, false);
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put("success", true);
        response.put("message", res.getMessage());
        ArrayNode productsArr = response.putArray("products");
        if (res.getData() instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof ProductDto p) {
                    ObjectNode prodNode = productsArr.addObject();
                    prodNode.put("productId", p.getId());
                    prodNode.put("productName", p.getName());
                    prodNode.put("category", p.getCategory());
                    prodNode.put("availableStock", p.getQuantity());
                    prodNode.put("unit", p.getUnit());
                    prodNode.put("unitPrice", p.getPrice());
                    prodNode.put("status", p.getStatus());
                }
            }
        }
        response.put("count", productsArr.size());

        return new SingleCallOutcome(response, List.of());
    }

    private SingleCallOutcome handleCheckInventoryAndPrice(String shopId, ObjectNode args) {
        String productName = extractRequiredNonBlankString(args, "productName");
        if (productName == null) {
            return invalidStringArgOutcome(args, "productName");
        }

        ToolExecutionResult res = voiceBusinessTools.checkInventoryAndPrice(shopId, productName);
        if (!res.isSuccess()) {
            return toolFailureOutcome(res, false);
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put("success", true);
        response.put("message", res.getMessage());
        if (res.getData() instanceof Map<?, ?> data) {
            copyField(data, "productId", response, "productId");
            copyField(data, "productName", response, "productName");
            copyField(data, "stockQuantity", response, "availableStock");
            copyField(data, "unit", response, "unit");
            copyField(data, "unitPrice", response, "unitPrice");
            copyField(data, "isLowStock", response, "isLowStock");
        }
        return new SingleCallOutcome(response, List.of());
    }

    private SingleCallOutcome handleSearchCustomerAndLedger(String shopId, ObjectNode args) {
        String customerName = extractRequiredNonBlankString(args, "customerName");
        if (customerName == null) {
            return invalidStringArgOutcome(args, "customerName");
        }

        ToolExecutionResult res = voiceBusinessTools.searchCustomerAndLedger(shopId, customerName);
        if (!res.isSuccess()) {
            return toolFailureOutcome(res, false);
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put("success", true);
        response.put("message", res.getMessage());
        if (res.getData() instanceof Map<?, ?> data) {
            copyField(data, "customerId", response, "customerId");
            copyField(data, "customerName", response, "customerName");
            copyField(data, "phone", response, "phone");
            copyField(data, "outstandingBalance", response, "outstandingBalance");
        }
        return new SingleCallOutcome(response, List.of());
    }

    private SingleCallOutcome handleCalculateSale(String shopId, ObjectNode args, String spokenTranscript) {
        if (!args.has("items") || args.get("items").isNull()) {
            return errorOutcome("MISSING_ARGUMENT", "Missing required argument 'items'.");
        }
        JsonNode itemsNode = args.get("items");
        if (!itemsNode.isArray() || itemsNode.isEmpty()) {
            return errorOutcome("INVALID_ARGUMENTS", "Argument 'items' must be a non-empty array.");
        }

        List<Map<String, Object>> requestedItems = new ArrayList<>();
        for (int i = 0; i < itemsNode.size(); i++) {
            JsonNode itemNode = itemsNode.get(i);
            if (itemNode == null || !itemNode.isObject()) {
                return errorOutcome("INVALID_ARGUMENTS", "Each entry in 'items' must be an object.");
            }

            JsonNode nameNode = itemNode.has("productName") ? itemNode.get("productName") : itemNode.get("name");
            if (nameNode == null || nameNode.isNull() || !nameNode.isTextual() || nameNode.asText().trim().isEmpty()) {
                return errorOutcome("INVALID_ARGUMENTS", "Item at index " + i + " requires a non-empty string 'productName'.");
            }

            JsonNode qtyNode = itemNode.get("quantity");
            if (qtyNode == null || qtyNode.isNull() || !qtyNode.isNumber()) {
                return errorOutcome("INVALID_ARGUMENTS", "Item '" + nameNode.asText().trim() + "' requires a numeric 'quantity'.");
            }

            BigDecimal quantity = qtyNode.decimalValue();
            if (quantity.compareTo(BigDecimal.ZERO) <= 0) {
                return errorOutcome("INVALID_QUANTITY", "Quantity for '" + nameNode.asText().trim() + "' must be greater than zero.");
            }

            Map<String, Object> mappedItem = new HashMap<>();
            mappedItem.put("name", nameNode.asText().trim());
            mappedItem.put("quantity", quantity);
            JsonNode unit = itemNode.path("unit");
            if (!unit.isTextual() || unit.asText().isBlank()) {
                return errorOutcome("CLARIFY_ITEM", "Specify the stock unit for " + nameNode.asText().trim());
            }
            mappedItem.put("unit", unit.asText().trim());
            requestedItems.add(mappedItem);
        }

        String customerName = null;
        if (args.has("customerName") && !args.get("customerName").isNull()) {
            if (!args.get("customerName").isTextual()) {
                return errorOutcome("INVALID_ARGUMENT_TYPE", "Argument 'customerName' must be a string.");
            }
            String trimmedCustomer = args.get("customerName").asText().trim();
            if (!trimmedCustomer.isEmpty()) {
                customerName = trimmedCustomer;
            }
        }

        String paymentMode = null;
        if (args.has("paymentMode") && !args.get("paymentMode").isNull()) {
            if (!args.get("paymentMode").isTextual()) {
                return errorOutcome("INVALID_ARGUMENT_TYPE", "Argument 'paymentMode' must be a string.");
            }
            String normalizedMode = args.get("paymentMode").asText().trim().toUpperCase(Locale.ROOT);
            if (!normalizedMode.isEmpty()) {
                if (!ALLOWED_PAYMENT_MODES.contains(normalizedMode)) {
                    return errorOutcome("INVALID_ARGUMENTS", "Unsupported paymentMode '" + normalizedMode + "'.");
                }
                paymentMode = normalizedMode;
            }
        }

        BigDecimal claimedAmount = null;
        if (args.has("claimedAmount") && !args.get("claimedAmount").isNull()) {
            if (!args.get("claimedAmount").isNumber()) {
                return errorOutcome("INVALID_ARGUMENT_TYPE", "Argument 'claimedAmount' must be a number.");
            }
            claimedAmount = args.get("claimedAmount").decimalValue();
            if (claimedAmount.compareTo(BigDecimal.ZERO) < 0) {
                return errorOutcome("INVALID_ARGUMENTS", "Argument 'claimedAmount' cannot be negative.");
            }
        }

        if (customerName == null || paymentMode == null ||
                (claimedAmount == null && !"KHATA".equals(paymentMode) && !"CREDIT".equals(paymentMode))) {
            return errorOutcome("CLARIFY_PAYMENT", "Specify customer, payment mode and amount received, or full Khata credit.");
        }
        ToolExecutionResult res = voiceBusinessTools.calculateSale(
                shopId,
                customerName,
                requestedItems,
                paymentMode,
                claimedAmount,
                spokenTranscript != null ? spokenTranscript : "Gemini Live voice sale"
        );

        if (!res.isSuccess()) {
            return toolFailureOutcome(res, true);
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put("success", true);
        response.put("status", "CONFIRMATION_REQUIRED");
        response.put("confirmationRequired", true);
        response.put("message", res.getMessage());

        if (res.getData() instanceof Map<?, ?> data) {
            copyField(data, "draftId", response, "draftId");
            copyField(data, "customerName", response, "customerName");
            copyField(data, "items", response, "items");
            copyField(data, "totalAmount", response, "totalAmount");
            copyField(data, "amountPaid", response, "amountPaid");
            copyField(data, "amountCredit", response, "amountCredit");
            copyField(data, "paymentMode", response, "paymentMode");
            copyField(data, "verificationStatus", response, "verificationStatus");
            copyField(data, "verificationNotes", response, "verificationNotes");
        }

        List<ObjectNode> events = new ArrayList<>();
        events.add(buildStateEvent("CONFIRMATION_REQUIRED"));

        ObjectNode cardMsg = objectMapper.createObjectNode();
        cardMsg.put("type", "confirmation_card");
        cardMsg.put("spokenReply", res.getMessage());
        cardMsg.set("data", objectMapper.valueToTree(res.getData()));
        events.add(cardMsg);

        return new SingleCallOutcome(response, events);
    }

    private SingleCallOutcome handleFinalizeSale(String shopId, String userId, ObjectNode args) {
        String draftId = extractRequiredNonBlankString(args, "draftId");
        if (draftId == null) {
            return invalidStringArgOutcome(args, "draftId");
        }

        ToolExecutionResult res = voiceBusinessTools.finalizeSale(shopId, userId, draftId);
        if (!res.isSuccess()) {
            return toolFailureOutcome(res, true);
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put("success", true);
        response.put("message", res.getMessage());
        if (res.getData() instanceof Map<?, ?> data) {
            copyField(data, "saleId", response, "saleId");
            copyField(data, "totalAmount", response, "finalAmount");
            copyField(data, "totalAmount", response, "totalAmount");
            copyField(data, "customerName", response, "customerName");
            copyField(data, "amountPaid", response, "amountPaid");
            copyField(data, "amountCredit", response, "amountCredit");
            copyField(data, "paymentMode", response, "paymentMode");
            copyField(data, "paymentStatus", response, "paymentStatus");
            copyField(data, "transactionStatus", response, "transactionStatus");
        }

        List<ObjectNode> events = new ArrayList<>();
        ObjectNode finalizedMsg = objectMapper.createObjectNode();
        finalizedMsg.put("type", "sale_finalized");
        finalizedMsg.put("spokenReply", res.getMessage());
        finalizedMsg.set("data", objectMapper.valueToTree(res.getData()));
        events.add(finalizedMsg);

        return new SingleCallOutcome(response, events);
    }

    private SingleCallOutcome handleQuerySalesSummary(String shopId, ObjectNode args) {
        String period = extractRequiredNonBlankString(args, "period");
        if (period == null) {
            return invalidStringArgOutcome(args, "period");
        }

        ToolExecutionResult res = voiceBusinessTools.querySalesSummary(shopId, period);
        if (!res.isSuccess()) {
            return toolFailureOutcome(res, true);
        }

        ObjectNode response = objectMapper.createObjectNode();
        response.put("success", true);
        response.put("message", res.getMessage());
        if (res.getData() instanceof Map<?, ?> data) {
            copyField(data, "period", response, "period");
            copyField(data, "totalSales", response, "totalSales");
            copyField(data, "receivedSales", response, "receivedSales");
            copyField(data, "creditSales", response, "creditSales");
            copyField(data, "transactionCount", response, "transactionCount");
        }
        return new SingleCallOutcome(response, List.of());
    }

    private String extractRequiredNonBlankString(ObjectNode args, String field) {
        if (!args.has(field) || args.get(field).isNull() || !args.get(field).isTextual()) {
            return null;
        }
        String val = args.get(field).asText().trim();
        return val.isEmpty() ? null : val;
    }

    private SingleCallOutcome invalidStringArgOutcome(ObjectNode args, String field) {
        if (!args.has(field) || args.get(field).isNull()) {
            return errorOutcome("MISSING_ARGUMENT", "Missing required argument '" + field + "'.");
        }
        if (!args.get(field).isTextual()) {
            return errorOutcome("INVALID_ARGUMENT_TYPE", "Argument '" + field + "' must be a string.");
        }
        return errorOutcome("INVALID_ARGUMENTS", "Argument '" + field + "' cannot be blank.");
    }

    private SingleCallOutcome toolFailureOutcome(ToolExecutionResult res, boolean emitFrontendError) {
        String code = res.getErrorCode() != null ? res.getErrorCode() : "TOOL_ERROR";
        String msg = res.getMessage() != null ? res.getMessage() : "Unable to complete request.";

        ObjectNode response = objectMapper.createObjectNode();
        response.put("success", false);
        response.put("errorCode", code);
        response.put("message", msg);

        List<ObjectNode> events = emitFrontendError
                ? List.of(buildFrontendError(code, msg))
                : List.of();
        return new SingleCallOutcome(response, events);
    }

    private SingleCallOutcome errorOutcome(String errorCode, String message) {
        ObjectNode response = objectMapper.createObjectNode();
        response.put("success", false);
        response.put("errorCode", errorCode);
        response.put("message", message);

        return new SingleCallOutcome(response, List.of(buildFrontendError(errorCode, message)));
    }

    private ObjectNode buildFrontendError(String errorCode, String message) {
        ObjectNode errMsg = objectMapper.createObjectNode();
        errMsg.put("type", "error");
        errMsg.put("errorCode", errorCode);
        errMsg.put("message", message);
        return errMsg;
    }

    private ObjectNode buildStateEvent(String state) {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("type", "state");
        node.put("state", state);
        return node;
    }

    private void copyField(Map<?, ?> source, String sourceKey, ObjectNode target, String targetKey) {
        Object val = source.get(sourceKey);
        if (val != null) {
            target.set(targetKey, objectMapper.valueToTree(val));
        }
    }
}
