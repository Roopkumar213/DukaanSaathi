package com.dukaanai.backend.service.impl;

import com.dukaanai.backend.dto.AiDtos.NaturalSaleParseResponse;
import com.dukaanai.backend.dto.AiDtos.ParsedSaleItem;
import com.dukaanai.backend.service.AIService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service("mockAIService")
public class MockAIService implements AIService {

    // Extract explicit fields only. Unknown values stay blank in the review form.
    private static final Pattern CUSTOMER = Pattern.compile("(?iu)(?:^([\\p{L}\\p{M}]+)\\s+(?:ki|ko|bought)\\b|\\bto\\s+([\\p{L}\\p{M}]+))");
    private static final Pattern ITEM = Pattern.compile(
            "(?iu)(?<![\\d.\\-])(\\d+(?:\\.\\d+)?)\\s*(kg|kilo|litre|liter|l|pcs|pieces|packets?|g|ml)\\s+"
            + "([\\p{L}\\p{M}]+(?:\\s+[\\p{L}\\p{M}]+)*?)(?=\\s*(?:$|[,₹\\d]|\\b(?:and|icha|ammanu|to|given|for|paid|cash|upi|credit|khata|total|rs)\\b))");
    private static final Pattern PAID = Pattern.compile(
            "(?iu)(?:\\b(?:paid|received)\\s*(?:₹|rs\\.?)?\\s*(\\d+(?:\\.\\d+)?)|(?<![\\d.\\-])(\\d+(?:\\.\\d+)?)\\s*(?:paid|received|de diya|mil gaye)\\b)");
    private static final Pattern TOTAL = Pattern.compile(
            "(?iu)(?:total\\s*(?:₹|rs\\.?)?\\s*|₹\\s*|\\brs\\.?\\s+)(\\d+(?:\\.\\d+)?)|(?<![\\d.\\-])(\\d+(?:\\.\\d+)?)\\s*(?:rupees|rs|rupaye)\\b");

    private static String capture(Matcher matcher) {
        return matcher.group(1) == null ? matcher.group(2) : matcher.group(1);
    }

    private static BigDecimal amount(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        if (!matcher.find()) return null;
        String value = capture(matcher);
        return matcher.find() ? null : new BigDecimal(value);
    }

    @Override
    public NaturalSaleParseResponse parseNaturalSale(String text) {
        Matcher customer = CUSTOMER.matcher(text.trim());
        List<ParsedSaleItem> items = new ArrayList<>();
        Matcher item = ITEM.matcher(text);
        while (item.find()) {
            String name = item.group(3);
            String unit = switch (item.group(2).toLowerCase(java.util.Locale.ROOT)) {
                case "kilo" -> "kg";
                case "liter", "litre", "l" -> "L";
                case "pieces" -> "pcs";
                case "packet" -> "packets";
                default -> item.group(2);
            };
            items.add(ParsedSaleItem.builder()
                    .name(Character.toUpperCase(name.charAt(0)) + name.substring(1))
                    .quantity(new BigDecimal(item.group(1))).unit(unit).build());
        }

        BigDecimal paid = amount(PAID, text);
        BigDecimal total = amount(TOTAL, PAID.matcher(text).replaceAll(" "));
        String mode = text.matches("(?iu).*\\b(khata|udhar|credit)\\b.*") ? "KHATA"
                : text.matches("(?iu).*\\b(upi|gpay|paytm|phonepe)\\b.*") ? "UPI"
                : text.matches("(?iu).*\\bcash\\b.*") ? "CASH" : null;
        return NaturalSaleParseResponse.builder()
                .customerName(customer.find() ? capture(customer) : null)
                .items(items).totalAmount(total).amountPaid(paid)
                .amountCredit(total == null || paid == null ? null : total.subtract(paid))
                .paymentMode(mode).rawText(text).build();
    }

    @Override
    public String askAssistant(String prompt, String systemInstruction) {
        return "DukaanAI Assistant is ready. Ask specific questions about your inventory, sales, customers, or khata balances.";
    }

    @Override
    public String generateGroundedResponse(String question, String intent, String groundedDataJson, String language) {
        // Mock / deterministic response based directly on provided grounded data
        return null;
    }
}
