package com.dukaanai.backend.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;

/** A suggested draft must have support in the current utterance, even with constrained decoding. */
final class DraftEvidence {
    private static final Pattern TOKENS = Pattern.compile("(?U)\\d+(?:\\.\\d+)?|[\\p{L}\\p{M}]+");
    private static final Map<String,BigDecimal> NUMBERS = new HashMap<>();
    static {
        String[][] words = {
            {"one","two","three","four","five","six","seven","eight","nine","ten"},
            {"ఒక","రెండు","మూడు","నాలుగు","ఐదు","ఆరు","ఏడు","ఎనిమిది","తొమ్మిది","పది"},
            {"एक","दो","तीन","चार","पाँच","छह","सात","आठ","नौ","दस"},
            {"oka","rendu","moodu","nalugu","aidu","aaru","edu","enimidi","tommidi","padi"},
            {"ek","do","teen","char","paanch","chhe","saat","aath","nau","das"}
        };
        for (var row : words) for (int i=0;i<row.length;i++) NUMBERS.put(row[i],BigDecimal.valueOf(i+1));
        for (var word : List.of("half","ఆర","అర","आधा","आधे","aadha")) NUMBERS.put(word,new BigDecimal("0.5"));
        for (var word : List.of("quarter","పావు","चौथाई","पाव","paav")) NUMBERS.put(word,new BigDecimal("0.25"));
        for (var word : List.of("hundred","వంద","सौ","sau")) NUMBERS.put(word,BigDecimal.valueOf(100));
    }

    static String missing(JsonNode plan, String current) {
        String op = plan.path("op").asText();
        if (!Set.of("sale","restock","repay","correct","change").contains(op)) return null;
        String text = current.toLowerCase(Locale.ROOT);
        List<BigDecimal> amounts = amounts(text);
        return check(plan, op, text, amounts);
    }

    static List<BigDecimal> amounts(String text) {
        text=text.replaceAll("(?U)\\bquarter of a (?=kg|kilo)", "quarter ")
                 .replaceAll("(?U)\\b(three quarters?(?: of a)?|पौने|तीन चौथाई)\\s+(?=kg|kilo|किलो)", "0.75 ")
                 .replaceAll("(?U)\\b(?:a|an) (?=packet|kilo|litre|liter|hundred)", "1 ")
                 .replaceAll("(?U)\\b(half|quarter) 1 ", "$1 ");
        // Telugu standalone లీటరు / కిలో implies one only at the start of a cash question.
        text=text.replaceFirst("^(?=లీటరు |లీటర్ |కిలో )","1 ");
        var hundreds = Pattern.compile("(?U)\\b([\\p{L}\\p{M}]+|[1-9])\\s+(?:hundred|सौ|వందలు|వందల)\\b").matcher(text);
        text=hundreds.replaceAll(m -> {
            String n=m.group(1);
            var count=Character.isDigit(n.charAt(0)) ? new BigDecimal(n) : NUMBERS.get(n);
            return count!=null && count.compareTo(BigDecimal.TEN)<=0 ? count.movePointRight(2).toPlainString() : m.group();
        });
        List<BigDecimal> amounts = new ArrayList<>();
        var tokens = TOKENS.matcher(text);
        while (tokens.find()) {
            String part = tokens.group();
            if (Character.isDigit(part.charAt(0))) amounts.add(new BigDecimal(part));
            else if (NUMBERS.containsKey(part)) amounts.add(NUMBERS.get(part));
        }
        return amounts;
    }

    private static String check(JsonNode plan, String op, String text, List<BigDecimal> amounts) {
        if ("change".equals(op)) {
            if (!take(amounts,plan.path("amount"))) return "How much did the customer hand over?";
            for (var item : plan.path("items")) {
                if (!take(amounts,item.path("qty"))) return "Please repeat the quantities and cash received.";
            }
            return null;
        }
        if ("repay".equals(op)) return take(amounts,plan.path("amount")) ? null : "How much was paid?";
        if ("restock".equals(op) && plan.has("price") && !take(amounts,plan.get("price")))
            return "What price should I use?";
        for (var item : plan.path("items")) {
            String name = item.path("name").asText().trim().toLowerCase(Locale.ROOT);
            if (!"correct".equals(op) && !ProductAliases.mentioned(text,name))
                return "Which product do you mean?";
            if (!take(amounts,item.path("qty"))) {
                // In Telugu a standalone కిలో is a unit quantity. Do not reuse an explicit number.
                if (item.path("qty").decimalValue().compareTo(BigDecimal.ONE)==0
                        && Set.of("kg","kilo","kilogram").contains(item.path("unit").asText().toLowerCase(Locale.ROOT))
                        && text.matches("(?s).*(?U)\\bకిలో\\b.*") && !text.matches("(?s).*\\p{Nd}.*")) {
                    text = text.replaceFirst("(?U)\\bకిలో\\b"," ");
                    continue;
                }
                return "What quantity of " + name + " should I use?";
            }
        }
        return null;
    }

    private static boolean take(List<BigDecimal> amounts, JsonNode value) {
        if (!value.isNumber() || value.decimalValue().signum()<=0) return false;
        for (int i=0;i<amounts.size();i++) if (amounts.get(i).compareTo(value.decimalValue())==0) {
            amounts.remove(i);
            return true;
        }
        return false;
    }
}
