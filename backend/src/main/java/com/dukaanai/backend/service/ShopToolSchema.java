package com.dukaanai.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.*;

/** One constrained planning call. Only the server can look up facts or execute a tool. */
final class ShopToolSchema {
    private final ObjectNode format;
    private final Map<String, JsonNode> contracts = new HashMap<>();
    private final ObjectMapper mapper;

    ShopToolSchema(ObjectMapper mapper) {
        this.mapper = mapper;
        format = mapper.createObjectNode().put("type", "json_schema");
        format.putObject("json_schema").put("name", "shop_plan").put("strict", true)
                .putObject("schema").putArray("anyOf");
        group("sale", "customer items", "method amount full due");
        group("append", "items", "");
        group("budgetSale", "name amount", "customer");
        group("payment", "", "method amount full due");
        group("stockPrice", "", "price keep selling");
        group("transactions","source date","customer method credit");
        group("threshold","items","");
        group("share","", "customer a b");
        group("purchase","amount","");
        group("activity highest navigate closing clearMemory confirm draftStatus", "", "");
        group("restock", "items", "price selling keep");
        group("repay", "customer amount", "method");
        group("correct quote packs", "items", "");
        group("capacity", "items", "count");
        group("change", "items amount", "");
        group("lookup comparePrice replenish", "items", "");
        group("multiply add subtract divide", "a b", "currency");
        group("dues", "customer", "amount");
        group("compareDues", "customer other", "");
        group("report", "daysAgo", "");
        group("compareDays", "daysAgo otherDaysAgo", "");
        group("clarify advice", "answer", "");
        group("current minimums list low debtors cancel reconsider", "", "");
    }

    ObjectNode format() { return format.deepCopy(); }

    // Narrow extraction for cash questions. The answer can only be a read or a clarification.
    ObjectNode changeFormat() {
        var copy = format();
        var alternatives = (com.fasterxml.jackson.databind.node.ArrayNode)copy.at("/json_schema/schema/anyOf");
        alternatives.removeAll();
        for (String op : List.of("change","clarify")) {
            ObjectNode option=contracts.get(op).deepCopy();
            ((ObjectNode)option.at("/properties/op")).putArray("enum").add(op);
            alternatives.add(option);
        }
        return copy;
    }

    private ObjectNode object() {
        var o = mapper.createObjectNode().put("type", "object").put("additionalProperties", false);
        o.putObject("properties");
        o.putArray("required");
        return o;
    }

    private void group(String names, String mandatory, String optional) {
        var o = object();
        var props = (ObjectNode)o.get("properties");
        var ops = props.putObject("op").put("type","string").putArray("enum");
        for (String name : names.split(" ")) {
            ops.add(name);
            contracts.put(name, o);
        }
        var required = o.withArray("required").add("op");
        for (String key : mandatory.split(" ")) if (!key.isEmpty()) required.add(key);
        for (String key : (mandatory + " " + optional).trim().split(" ")) {
            if (key.isEmpty()) continue;
            var field = props.putObject(key);
            switch (key) {
                case "items" -> {
                    var line = object();
                    var details = (ObjectNode)line.get("properties");
                    details.putObject("name").put("type","string");
                    line.withArray("required").add("name");
                    if (!names.startsWith("lookup") && !names.equals("threshold")) {
                        details.putObject("qty").put("type","number");
                        details.putObject("unit").put("type","string");
                        line.withArray("required").add("qty");
                    }
                    field.put("type","array").put("minItems",1).put("maxItems",30).set("items",line);
                }
                case "daysAgo", "otherDaysAgo" -> field.put("type","integer");
                case "due", "price", "a", "b", "amount", "count" -> field.put("type","number");
                case "selling", "currency", "full", "credit", "keep" -> field.put("type","boolean");
                case "method" -> {
                    var modes=field.put("type","string").putArray("enum").add("CASH").add("UPI");
                    if (names.equals("sale") || names.equals("payment")) modes.add("KHATA");
                }
                default -> field.put("type","string");
            }
        }
        ((com.fasterxml.jackson.databind.node.ArrayNode)format.at("/json_schema/schema/anyOf")).add(o);
    }

    // Validate again locally, including responses from providers that ignore strict mode.
    boolean accepts(JsonNode plan) {
        if (plan == null || !plan.isObject()) return false;
        var op = plan.path("op").asText();
        var contract = contracts.get(op);
        if (contract == null || !matches(contract, plan)) return false;
        if (plan.has("customer") && !"sale".equals(op) && plan.path("customer").asText().isBlank()) return false;
        return switch (op) {
            case "threshold", "correct", "restock", "replenish", "capacity", "packs" -> plan.path("items").size() == 1;
            case "comparePrice" -> plan.path("items").size() == 2;
            default -> true;
        };
    }

    private boolean matches(JsonNode schema, JsonNode value) {
        if (schema == null) return false;
        if (schema.has("enum")) {
            for (var choice : schema.get("enum")) if (choice.equals(value)) return true;
            return false;
        }
        return switch (schema.path("type").asText()) {
            case "object" -> {
                if (!value.isObject()) yield false;
                for (var k : schema.get("required")) if (!value.has(k.asText())) yield false;
                var fields = value.fields();
                while (fields.hasNext()) {
                    var f = fields.next();
                    if (!matches(schema.get("properties").get(f.getKey()), f.getValue())) yield false;
                    if (f.getValue().isTextual() && f.getValue().asText().isBlank()
                            && !"customer".equals(f.getKey())) yield false;
                }
                yield true;
            }
            case "array" -> {
                if (!value.isArray() || value.isEmpty() || value.size() > 30) yield false;
                for (var item : value) if (!matches(schema.get("items"), item)) yield false;
                yield true;
            }
            case "number" -> value.isNumber() && Double.isFinite(value.asDouble());
            case "integer" -> value.isIntegralNumber() && value.canConvertToInt();
            case "boolean" -> value.isBoolean();
            case "string" -> value.isTextual();
            default -> false;
        };
    }
}
