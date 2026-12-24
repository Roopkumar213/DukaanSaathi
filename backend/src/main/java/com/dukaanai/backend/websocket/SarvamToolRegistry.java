package com.dukaanai.backend.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Defines Sarvam API compatible function declarations backed by {@link com.dukaanai.backend.service.VoiceBusinessTools}.
 */
@Component
@RequiredArgsConstructor
public class SarvamToolRegistry {

    public static final String FN_SEARCH_PRODUCTS = "searchProducts";
    public static final String FN_CHECK_INVENTORY_AND_PRICE = "checkInventoryAndPrice";
    public static final String FN_SEARCH_CUSTOMER_AND_LEDGER = "searchCustomerAndLedger";
    public static final String FN_CALCULATE_SALE = "calculateSale";
    public static final String FN_QUERY_SALES_SUMMARY = "querySalesSummary";

    private final ObjectMapper objectMapper;

    public ArrayNode buildToolsArray() {
        ArrayNode tools = objectMapper.createArrayNode();
        for (ObjectNode fn : List.of(inventoryOverview(), functionDeclaration("prepareStock",
                "Review an explicit stock addition. Price is selling price per unit in INR. Omit unknown price. Never save.",
                Map.of("name", stringProp("Product name"), "quantity", numberProp("Positive quantity added"),
                       "unit", stringProp("Stock unit, e.g. kg"), "price", numberProp("Explicit selling price per unit")),
                List.of("name", "quantity", "unit")), buildSearchProductsDeclaration(), buildCheckInventoryAndPriceDeclaration(),
                buildSearchCustomerAndLedgerDeclaration(), buildCalculateSaleDeclaration(), buildQuerySalesSummaryDeclaration())) {
            tools.addObject().put("type", "function").set("function", fn);
        }
        return tools;
    }

    private ObjectNode inventoryOverview() {
        var view = stringProp("Choose the user's intended inventory view.");
        view.putArray("enum").add("CURRENT").add("MINIMUMS").add("LOW");
        return functionDeclaration("inventoryOverview",
                "Read the whole store inventory. CURRENT for what is on hand, remaining amounts, quantities, "
                + "or a list without a threshold request. MINIMUMS for each item's reorder point alongside its quantity. "
                + "LOW only for items running short or needing replenishment. Follow the latest correction, "
                + "not a negated phrase. Never for stock changes, specific products, prices or general advice.",
                Map.of("view", view), List.of("view"));
    }

    private ObjectNode buildSearchProductsDeclaration() {
        Map<String, ObjectNode> props = new LinkedHashMap<>();
        props.put("query", stringProp(
                "Product name or partial keyword to search in the shop catalog (for example 'rice', 'sugar', or empty string for all products)."
        ));
        return functionDeclaration(
                FN_SEARCH_PRODUCTS,
                "Search products in the authenticated shop's inventory catalog by name or keyword.",
                props,
                List.of("query")
        );
    }

    private ObjectNode buildCheckInventoryAndPriceDeclaration() {
        Map<String, ObjectNode> props = new LinkedHashMap<>();
        props.put("productName", stringProp(
                "Exact or partial name of the product to check (for example 'Rice' or 'Sugar')."
        ));
        return functionDeclaration(
                FN_CHECK_INVENTORY_AND_PRICE,
                "Check the authoritative available stock quantity, measurement unit, and selling price of a product in the authenticated shop.",
                props,
                List.of("productName")
        );
    }

    private ObjectNode buildSearchCustomerAndLedgerDeclaration() {
        Map<String, ObjectNode> props = new LinkedHashMap<>();
        props.put("customerName", stringProp(
                "Name or phone number of the customer to look up in the Khata ledger."
        ));
        return functionDeclaration(
                FN_SEARCH_CUSTOMER_AND_LEDGER,
                "Search for a registered customer in the authenticated shop and retrieve their current outstanding Khata credit balance.",
                props,
                List.of("customerName")
        );
    }

    private ObjectNode buildCalculateSaleDeclaration() {
        ObjectNode itemSchema = objectMapper.createObjectNode();
        itemSchema.put("type", "object");
        ObjectNode itemProps = itemSchema.putObject("properties");
        itemProps.set("productName", stringProp(
                "Product name from the shop catalog (e.g. 'Rice', 'Sugar')."
        ));
        itemProps.set("quantity", numberProp(
                "Positive quantity being sold in the product's catalog unit (must be greater than 0)."
        ));
        itemProps.set("unit", stringProp("Stock unit specified by the merchant. Ask if missing."));
        ArrayNode itemRequired = itemSchema.putArray("required");
        itemRequired.add("unit");
        itemRequired.add("productName");
        itemRequired.add("quantity");

        ObjectNode itemsProp = objectMapper.createObjectNode();
        itemsProp.put("type", "array");
        itemsProp.put("description", "Non-empty list of products and quantities to include in the sale.");
        itemsProp.set("items", itemSchema);

        ObjectNode paymentModeProp = objectMapper.createObjectNode();
        paymentModeProp.put("type", "string");
        paymentModeProp.put("description", "Payment mode reported by the shopkeeper: CASH, UPI, or KHATA.");
        ArrayNode modes = paymentModeProp.putArray("enum");
        modes.add("CASH");
        modes.add("UPI");
        modes.add("KHATA");

        Map<String, ObjectNode> props = new LinkedHashMap<>();
        props.put("items", itemsProp);
        props.put("customerName", stringProp(
                "Customer name supplied by the shopkeeper. Ask if missing."
        ));
        props.put("paymentMode", paymentModeProp);
        props.put("claimedAmount", numberProp(
                "Amount received in INR. Required for CASH and UPI. Omit both payment fields when payment is unspecified."
        ));

        return functionDeclaration(
                FN_CALCULATE_SALE,
                "Calculate an authoritative sale draft using database prices and stock checks without committing the transaction. Only draft explicitly requested sales. Never confirm a sale.",
                props,
                List.of("items", "customerName")
        );
    }

    private ObjectNode buildQuerySalesSummaryDeclaration() {
        ObjectNode periodProp = objectMapper.createObjectNode();
        periodProp.put("type", "string");
        periodProp.put("description", "Time period for the sales summary: 'today', 'week', 'month', or 'all'.");
        ArrayNode periods = periodProp.putArray("enum");
        periods.add("today");
        periods.add("week");
        periods.add("month");
        periods.add("all");

        Map<String, ObjectNode> props = new LinkedHashMap<>();
        props.put("period", periodProp);

        return functionDeclaration(
                FN_QUERY_SALES_SUMMARY,
                "Retrieve authoritative sales totals, received cash/UPI, credit amounts, and transaction count for the authenticated shop.",
                props,
                List.of("period")
        );
    }

    private ObjectNode functionDeclaration(
            String name,
            String description,
            Map<String, ObjectNode> properties,
            List<String> required) {
        ObjectNode fn = objectMapper.createObjectNode();
        fn.put("name", name);
        fn.put("description", description);

        ObjectNode parameters = fn.putObject("parameters");
        parameters.put("type", "object");
        ObjectNode propsNode = parameters.putObject("properties");
        properties.forEach(propsNode::set);

        if (required != null && !required.isEmpty()) {
            ArrayNode reqNode = parameters.putArray("required");
            required.forEach(reqNode::add);
        }
        return fn;
    }

    private ObjectNode stringProp(String description) {
        ObjectNode prop = objectMapper.createObjectNode();
        prop.put("type", "string");
        prop.put("description", description);
        return prop;
    }

    private ObjectNode numberProp(String description) {
        ObjectNode prop = objectMapper.createObjectNode();
        prop.put("type", "number");
        prop.put("description", description);
        return prop;
    }
}
