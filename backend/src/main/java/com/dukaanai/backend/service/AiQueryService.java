package com.dukaanai.backend.service;

import com.dukaanai.backend.dto.AiDtos.AiQueryResponse;
import com.dukaanai.backend.dto.AiDtos.NaturalSaleParseResponse;
import com.dukaanai.backend.dto.CustomerDtos.CustomerDto;
import com.dukaanai.backend.dto.CustomerDtos.PaymentDto;
import com.dukaanai.backend.dto.ProductDtos.ProductDto;
import com.dukaanai.backend.dto.SaleDtos.SaleResponse;
import com.dukaanai.backend.dto.SaleDtos.SaleSummaryDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AiQueryService {

    private final InventoryService inventoryService;
    private final CustomerKhataService customerKhataService;
    private final SaleService saleService;
    private final AIService aiService;
    private final ShopQuestions questions;

    /** The model extracts quantities and names. The catalog supplies every price. */
    public NaturalSaleParseResponse parseSale(String shopId, String text) {
        var sale = aiService.parseNaturalSale(text);
        BigDecimal total = BigDecimal.ZERO;
        for (var item : sale.getItems()) {
            var product = inventoryService.assistantMatches(shopId, item.getName()).stream()
                    .filter(p -> p.getName().equalsIgnoreCase(item.getName().trim())
                            || p.getName().equalsIgnoreCase(ProductAliases.canonical(item.getName())))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Check the item name against inventory."));
            if (item.getQuantity() == null || item.getQuantity().signum() <= 0
                    || !product.getUnit().equalsIgnoreCase(item.getUnit())) {
                throw new IllegalArgumentException("Specify quantity in " + product.getUnit());
            }
            if (item.getQuantity().compareTo(product.getQuantity()) > 0) {
                throw new IllegalArgumentException("Insufficient stock for " + product.getName());
            }
            item.setName(product.getName());
            item.setUnit(product.getUnit());
            item.setEstimatedPrice(product.getPrice());
            total = total.add(BillMath.line(product.getPrice(),item.getQuantity()));
        }
        if (sale.getCustomerName() == null || sale.getCustomerName().isBlank()
                || sale.getPaymentMode() == null || sale.getPaymentMode().isBlank()) {
            throw new IllegalArgumentException("Specify the customer and payment mode.");
        }
        if (sale.getAmountPaid() == null && !"KHATA".equalsIgnoreCase(sale.getPaymentMode())) {
            throw new IllegalArgumentException("Specify payment received or full Khata credit.");
        }
        BigDecimal paid = sale.getAmountPaid() == null ? BigDecimal.ZERO : sale.getAmountPaid();
        if (paid.signum() < 0 || paid.compareTo(total) > 0) {
            throw new IllegalArgumentException("Check the payment against the catalog total.");
        }
        sale.setTotalAmount(total);
        sale.setAmountPaid(paid);
        sale.setAmountCredit(total.subtract(paid));
        return sale;
    }

    @org.springframework.beans.factory.annotation.Autowired
    private ShopIntent intents;

    public AiQueryResponse executeQuery(String shopId,String question) {
        return executeQuery(shopId,question,"en");
    }

    public AiQueryResponse executeQuery(String shopId,String question,String language) {
        var plan=intents.plan(shopId,question,language,new ShopIntent.Snapshot(List.of(),java.util.Map.of()),"none");
        String op=plan.path("op").asText();
        String answer;
        try { answer=intents.read(shopId,plan); }
        catch (IllegalArgumentException e) { answer=e.getMessage(); }
        var result=AiQueryResponse.builder().queryType("SHOP_ANSWER");
        if ("navigate".equals(op)) return result.reply("Opening inventory.").data(java.util.Map.of("page","inventory")).build();
        if (answer!=null) return result.reply(intents.render(answer,language)).build();
        if ("draftStatus".equals(op) || ShopIntent.unverified(plan.path("answer").asText("")))
            return result.reply("Check Activity for completed transactions.").build();
        if ("clarify".equals(op) || "advice".equals(op)) return result.reply(plan.path("answer").asText()).build();
        return result.reply("Reconnect to the live assistant to continue. Nothing was saved.").build();
    }
}
