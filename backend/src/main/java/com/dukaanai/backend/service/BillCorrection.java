package com.dukaanai.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;

public record BillCorrection(List<Map<String,Object>> items, String summary, boolean unchanged) {
    private static final List<String> NUMBERS = List.of("zero","one","two","three","four","five","six",
            "seven","eight","nine","ten","eleven","twelve");
    private static final Pattern AMOUNT = Pattern.compile("(?<![\\w.])(\\d+(?:\\.\\d{1,3})?|"
            + String.join("|",NUMBERS) + ")(?![\\d.])");
    private static final String HELP = "Which item and quantity? Say change rice to 2 kg, or edit the bill below.";

    public static BillCorrection parse(JsonNode lines, String command, Map<String,String> aliases) {
        String text = command.replaceFirst("^(?:please )?(?:no[, ]+)?(?:bro[, ]+)?(?:i said|i meant|change|correct|make|update|actually)?[, ]*", "")
                .replaceFirst("[., ]+keep (?:the )?[\\p{L} ]+(?: unchanged)?$", "").trim();
        var amount = AMOUNT.matcher(text);
        if (!amount.find()) throw new IllegalArgumentException(HELP);
        String number = amount.group();
        String left = text.substring(0,amount.start()).replaceFirst("^(?:the )?(?:quantity of |quantity |it )?", "")
                .trim().replaceFirst("(?:^| )to$", "").trim();
        String right = text.substring(amount.end()).trim();
        if (amount.find() || text.matches(".*\\b(?:not|instead|except|don't)\\b.*"))
            throw new IllegalArgumentException(HELP);
        int n = NUMBERS.indexOf(number);
        BigDecimal qty = n < 0 ? new BigDecimal(number) : BigDecimal.valueOf(n);
        if (qty.signum() <= 0) throw new IllegalArgumentException("Use a quantity greater than zero.");
        String unit = "";
        String first = right.split(" ")[0];
        if (first.matches("kgs?|kilograms?|kilos?|g|grams?|l|litres?|liters?|ml|pcs?|pieces?|units?|packs?|packets?")) {
            unit = first.matches("kg.*|kilo.*") ? "kg" : first.matches("lit.*") ? "l"
                    : first.matches("grams?") ? "g" : first.matches("pieces?") ? "pcs" : first;
            right = right.substring(first.length()).trim();
        }
        String name = (left+" "+right.replaceFirst("^(?:of )?(?:the )?", "")).trim();
        String spokenName = name;
        if (!name.isEmpty()) name = ProductAliases.canonical(name).toLowerCase(Locale.ROOT);
        var matches = new ArrayList<JsonNode>();
        for (var item : lines) {
            String label = item.path("productName").asText().toLowerCase(Locale.ROOT);
            if (name.isEmpty() || ShopQuestions.has(label,Pattern.quote(name))
                    || spokenName.equals(aliases.get(item.path("productId").asText()))) matches.add(item);
        }
        if (matches.size()!=1) throw new IllegalArgumentException(HELP);
        var target = matches.getFirst();
        String expected = target.path("unit").asText();
        if (!unit.isEmpty() && !expected.equalsIgnoreCase(unit))
            throw new IllegalArgumentException("Specify the new quantity in " + expected + ".");
        return replace(lines,target,qty);
    }

    public static BillCorrection replace(JsonNode lines,JsonNode target,BigDecimal qty) {
        String expected=target.path("unit").asText();
        var items = new ArrayList<Map<String,Object>>();
        for (var line : lines) items.add(Map.of("name",line.path("productName").asText(),
                "unit",line.path("unit").asText(),"quantity",line == target ? qty : line.path("quantity").decimalValue()));
        return new BillCorrection(items,target.path("productName").asText()+" changed from "
                +ShopQuestions.fmt(target.path("quantity").decimalValue())+" to "+ShopQuestions.fmt(qty)+" "+expected+". ",
                target.path("quantity").decimalValue().compareTo(qty)==0);
    }
}
