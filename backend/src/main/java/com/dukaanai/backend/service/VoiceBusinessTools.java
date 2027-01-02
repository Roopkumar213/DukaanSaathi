package com.dukaanai.backend.service;

import com.dukaanai.backend.dto.CustomerDtos.CustomerDto;
import com.dukaanai.backend.dto.PaymentVerificationDtos.PaymentClaim;
import com.dukaanai.backend.dto.PaymentVerificationDtos.PaymentVerificationResult;
import com.dukaanai.backend.dto.ProductDtos.ProductDto;
import com.dukaanai.backend.dto.ProductDtos.ProductRequest;
import com.dukaanai.backend.dto.SaleDtos.CreateSaleRequest;
import com.dukaanai.backend.dto.SaleDtos.SaleItemRequest;
import com.dukaanai.backend.dto.SaleDtos.SaleResponse;
import com.dukaanai.backend.dto.SaleDtos.SaleSummaryDto;
import com.dukaanai.backend.entity.Customer;
import com.dukaanai.backend.entity.Product;
import com.dukaanai.backend.entity.Shop;
import com.dukaanai.backend.entity.VoiceTransactionAuditLog;
import com.dukaanai.backend.repository.CustomerRepository;
import com.dukaanai.backend.repository.ProductRepository;
import com.dukaanai.backend.repository.ShopRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class VoiceBusinessTools {

    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final ShopRepository shopRepository;
    private final SaleService saleService;
    private final AssistantCommits commits;
    private final InventoryService inventoryService;
    private final CustomerKhataService customerKhataService;
    private final PaymentVerificationService paymentVerificationService;
    private final AuditLogService auditLogService;
    private final ObjectMapper objectMapper;

    private static final long DRAFT_TTL_MILLIS = 15 * 60 * 1000L;

    // Cache of pending sales awaiting merchant confirmation
    private final Map<String, PendingSaleDraft> pendingSales = new java.util.concurrent.ConcurrentHashMap<>();

    // Bounded history of finalized/cancelled draft IDs (value = "<shopId>:<STATUS>") to reject duplicates safely
    private final Map<String, String> completedDraftStates = new java.util.concurrent.ConcurrentHashMap<>();

    @Getter
    @Setter
    @Builder
    public static class PendingSaleDraft {
        private String draftId;
        private String shopId;
        private String customerId;
        private String customerName;
        private List<PendingItem> items;
        private BigDecimal totalAmount;
        private BigDecimal amountPaid;
        private BigDecimal amountCredit;
        private String paymentMode;
        private String verificationStatus;
        private String auditLogId;
        private long createdAtMillis;
    }

    @Getter
    @Setter
    @Builder
    public static class PendingItem {
        private String productId;
        private String productName;
        private BigDecimal quantity;
        private String unit;
        private BigDecimal unitPrice;
        private BigDecimal subtotal;
        private BigDecimal availableStock;
    }

    @Getter
    @Setter
    @Builder
    public static class ToolExecutionResult {
        private boolean success;
        private String toolName;
        private String message;
        private Object data;
        private String errorCode;
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 1. DYNAMIC VOCABULARY GENERATION (Zero Hardcoding)
    // ─────────────────────────────────────────────────────────────────────────────
    public List<String> getShopContextVocabulary(String shopId) {
        Set<String> vocab = new LinkedHashSet<>();
        // Standard Kirana units & payment terms
        vocab.addAll(Arrays.asList("kg", "kilo", "gram", "packet", "litre", "bottle", "piece", "UPI", "Cash", "Khata", "Udhaar", "Biyyam", "Chawal", "Rice"));

        if (shopId == null || shopId.trim().isEmpty()) {
            return new ArrayList<>(vocab);
        }

        try {
            shopRepository.findById(shopId).ifPresent(s -> vocab.add(s.getName()));

            // Add real product names from merchant DB
            List<Product> products = productRepository.findByShopIdOrderByNameAsc(shopId);
            for (Product p : products) {
                vocab.add(p.getName());
            }

            // Add real customer names from merchant DB
            List<Customer> customers = customerRepository.findByShopIdOrderByNameAsc(shopId);
            for (Customer c : customers) {
                vocab.add(c.getName());
            }
        } catch (Exception ex) {
            log.warn("Could not load dynamic shop vocabulary for shopId {}: {}", shopId, ex.getMessage());
        }

        return new ArrayList<>(vocab);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 2. SEARCH PRODUCTS
    // ─────────────────────────────────────────────────────────────────────────────
    private static String describeProducts(List<ProductDto> products) {
        if (products.isEmpty()) return "Your inventory is empty.";
        return products.stream().map(p -> ShopQuestions.stockLine(
                p.getName(), p.getQuantity(), p.getUnit(), p.getMinStock()))
                .collect(Collectors.joining(".\n", "", "."));
    }

    public ToolExecutionResult searchProducts(String shopId, String query) {
        if (query == null || query.trim().isEmpty()) {
            List<ProductDto> all = inventoryService.getProducts(shopId);
            return ToolExecutionResult.builder()
                    .success(true)
                    .toolName("search_products")
                    .data(all)
                    .message(describeProducts(all))
                    .build();
        }

        List<ProductDto> matches = inventoryService.assistantMatches(shopId, query.trim());
        if (matches.isEmpty()) {
            return ToolExecutionResult.builder()
                    .success(false)
                    .toolName("search_products")
                    .errorCode("PRODUCT_NOT_FOUND")
                    .message(query + " is not currently available in your inventory.")
                    .build();
        }

        return ToolExecutionResult.builder()
                .success(true)
                .toolName("search_products")
                .data(matches)
                .message(describeProducts(matches))
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 3. GET PRODUCT PRICE & INVENTORY AUTHORITATIVELY
    // ─────────────────────────────────────────────────────────────────────────────
    public ToolExecutionResult checkInventoryAndPrice(String shopId, String productName) {
        List<ProductDto> matches = inventoryService.assistantMatches(shopId, productName);
        if (matches.isEmpty()) {
            return ToolExecutionResult.builder()
                    .success(false)
                    .toolName("check_inventory")
                    .errorCode("PRODUCT_NOT_FOUND")
                    .message(productName + " is not found in your inventory.")
                    .build();
        }

        ProductDto p = matches.stream().filter(item -> item.getName().equalsIgnoreCase(productName.trim()))
                .findFirst().orElse(matches.size() == 1 ? matches.getFirst() : null);
        if (p == null) return ToolExecutionResult.builder().success(false).toolName("check_inventory")
                .errorCode("AMBIGUOUS_PRODUCT").message("Which product? Please give its full name.").build();
        Map<String, Object> details = new HashMap<>();
        details.put("productId", p.getId());
        details.put("productName", p.getName());
        details.put("unitPrice", p.getPrice());
        details.put("stockQuantity", p.getQuantity());
        details.put("unit", p.getUnit());
        details.put("isLowStock", p.getQuantity().compareTo(p.getMinStock()) <= 0);

        return ToolExecutionResult.builder()
                .success(true)
                .toolName("check_inventory")
                .data(details)
                .message("You have " + p.getQuantity() + " " + p.getUnit() + " of " + p.getName() + " in stock, priced at ₹" + p.getPrice() + "/" + p.getUnit() + ".")
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 4. SEARCH CUSTOMER & GET LEDGER
    // ─────────────────────────────────────────────────────────────────────────────
    public ToolExecutionResult searchCustomerAndLedger(String shopId, String customerName) {
        List<CustomerDto> matches = customerKhataService.searchCustomers(shopId, customerName);
        if (matches.isEmpty()) {
            return ToolExecutionResult.builder()
                    .success(false)
                    .toolName("search_customer")
                    .errorCode("CUSTOMER_NOT_FOUND")
                    .message("No customer named '" + customerName + "' was found in your Khata records.")
                    .build();
        }

        CustomerDto c = matches.stream().filter(m -> m.getName().equalsIgnoreCase(customerName))
                .findFirst().orElse(matches.size() == 1 ? matches.getFirst() : null);
        if (c == null) {
            return ToolExecutionResult.builder().success(false).toolName("search_customer")
                    .errorCode("AMBIGUOUS_CUSTOMER").message("Please specify the full customer name.").build();
        }
        Map<String, Object> data = new HashMap<>();
        data.put("customerId", c.getId());
        data.put("customerName", c.getName());
        data.put("phone", c.getPhone());
        data.put("outstandingBalance", c.getBalance());

        String message = c.getBalance().compareTo(BigDecimal.ZERO) > 0
                ? c.getName() + " currently owes you ₹" + c.getBalance() + " on their Khata ledger."
                : c.getName() + " has no outstanding dues. Account is settled.";

        return ToolExecutionResult.builder()
                .success(true)
                .toolName("search_customer")
                .data(data)
                .message(message)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 5. CALCULATE SALE (Strict Authoritative Pricing & Inventory Validation)
    // ─────────────────────────────────────────────────────────────────────────────
    public ToolExecutionResult calculateSale(
            String shopId,
            String customerName,
            List<Map<String, Object>> requestedItems,
            String paymentMode,
            BigDecimal claimedAmount,
            String spokenTranscript) {

        if (requestedItems == null || requestedItems.isEmpty()) {
            return ToolExecutionResult.builder()
                    .success(false)
                    .toolName("calculate_sale")
                    .errorCode("EMPTY_ITEMS")
                    .message("No items were specified for the sale.")
                    .build();
        }

        List<PendingItem> pendingItems = new ArrayList<>();
        BigDecimal authoritativeTotal = BigDecimal.ZERO;

        for (Map<String, Object> reqItem : requestedItems) {
            String name = (String) reqItem.get("name");
            Object qtyObj = reqItem.get("quantity");
            if (name == null || name.isBlank()) {
                return ToolExecutionResult.builder().success(false).toolName("calculate_sale")
                        .errorCode("MISSING_ITEM").message("Please specify the product name.").build();
            }
            BigDecimal qty;
            try {
                qty = new BigDecimal(String.valueOf(qtyObj));
            } catch (NumberFormatException invalid) {
                return ToolExecutionResult.builder().success(false).toolName("calculate_sale")
                        .errorCode("INVALID_QUANTITY").message("Please specify a quantity for " + name).build();
            }

            if (qty.compareTo(BigDecimal.ZERO) <= 0) {
                return ToolExecutionResult.builder()
                        .success(false)
                        .toolName("calculate_sale")
                        .errorCode("INVALID_QUANTITY")
                        .message("Quantity for " + name + " must be greater than zero.")
                        .build();
            }

            // Find authoritative product in DB
            List<ProductDto> matches = inventoryService.assistantMatches(shopId, name);
            if (matches.isEmpty()) {
                return ToolExecutionResult.builder()
                        .success(false)
                        .toolName("calculate_sale")
                        .errorCode("PRODUCT_NOT_FOUND")
                        .message("Cannot create sale: '" + name + "' is not available in your store inventory.")
                        .build();
            }

            ProductDto dbProduct = matches.stream().filter(p -> p.getName().equalsIgnoreCase(name.trim())
                    || p.getName().equalsIgnoreCase(ProductAliases.canonical(name)))
                    .findFirst().orElse(null);
            if (dbProduct == null || !dbProduct.getUnit().equalsIgnoreCase((String) reqItem.get("unit"))) {
                return ToolExecutionResult.builder().success(false).toolName("calculate_sale")
                        .errorCode("CLARIFY_ITEM").message("Please specify the exact product and its stock unit for " + name).build();
            }

            // Strict Inventory Check: No negative stock
            if (dbProduct.getQuantity().compareTo(qty) < 0) {
                return ToolExecutionResult.builder()
                        .success(false)
                        .toolName("calculate_sale")
                        .errorCode("INSUFFICIENT_STOCK")
                        .message("Insufficient stock for " + dbProduct.getName() + ". Available: " +
                                dbProduct.getQuantity() + " " + dbProduct.getUnit() + ", requested: " + qty + " " + dbProduct.getUnit() + ".")
                        .build();
            }

            BigDecimal unitPrice = dbProduct.getPrice();
            BigDecimal subtotal = BillMath.line(unitPrice,qty);
            authoritativeTotal = authoritativeTotal.add(subtotal);

            pendingItems.add(PendingItem.builder()
                    .productId(dbProduct.getId())
                    .productName(dbProduct.getName())
                    .quantity(qty)
                    .unit(dbProduct.getUnit())
                    .unitPrice(unitPrice)
                    .subtotal(subtotal)
                    .availableStock(dbProduct.getQuantity())
                    .build());
        }

        // Determine Payment Split
        String mode = paymentMode == null ? "" : paymentMode.toUpperCase();
        boolean undecided = "PENDING".equals(mode) && claimedAmount == null;
        boolean onCredit = "KHATA".equals(mode) || "CREDIT".equals(mode);
        BigDecimal paid = onCredit && claimedAmount == null ? BigDecimal.ZERO : claimedAmount;
        if (customerName == null || customerName.isBlank() || (!undecided && (paid == null || paid.signum() < 0
                || paid.compareTo(authoritativeTotal) > 0 || (onCredit && paid.signum() != 0)
                || (!onCredit && !"CASH".equals(mode) && !"UPI".equals(mode))))) {
            return ToolExecutionResult.builder().success(false).toolName("calculate_sale")
                    .errorCode("CLARIFY_PAYMENT")
                    .message("Specify the customer and amount received by cash or UPI, or say khata for full credit.").build();
        }
        BigDecimal credit = undecided ? null : authoritativeTotal.subtract(paid);

        // Payment Verification Check
        PaymentVerificationResult verResult = undecided ? null : paymentVerificationService.verifyClaim(
                PaymentClaim.builder()
                        .shopId(shopId)
                        .customerName(customerName)
                        .billAmount(authoritativeTotal)
                        .claimedAmount(paid)
                        .paymentMode(mode)
                        .build()
        );

        // Resolve Customer ID if exists
        String customerId = null;
        if (customerName != null && !customerName.trim().isEmpty()) {
            List<CustomerDto> custMatches = customerKhataService.searchCustomers(shopId, customerName);
            customerId = custMatches.stream().filter(c -> c.getName().equalsIgnoreCase(customerName.trim()))
                    .map(CustomerDto::getId).findFirst().orElse(null);
        }

        String draftId = UUID.randomUUID().toString();

        // Audit log initial intent
        VoiceTransactionAuditLog auditEntry = auditLogService.logTransaction(
                shopId,
                null,
                "VOICE",
                spokenTranscript,
                "CREATE_SALE",
                "Items: " + pendingItems.size() + ", Total: ₹" + authoritativeTotal,
                undecided ? "Payment pending merchant selection" : "Calculated ₹" + authoritativeTotal + " (" + paid + " paid, " + credit + " credit)",
                null,
                null,
                "PENDING_CONFIRMATION"
        );

        PendingSaleDraft draft = PendingSaleDraft.builder()
                .draftId(draftId)
                .shopId(shopId)
                .customerId(customerId)
                .customerName(customerName != null ? customerName : "Walk-in Customer")
                .items(pendingItems)
                .totalAmount(authoritativeTotal)
                .amountPaid(paid)
                .amountCredit(credit)
                .paymentMode(mode)
                .verificationStatus(undecided ? "PENDING" : verResult.getStatus())
                .auditLogId(auditEntry.getId())
                .createdAtMillis(System.currentTimeMillis())
                .build();

        pendingSales.put(draftId, draft);

        Map<String, Object> responseData = new HashMap<>();
        responseData.put("draftId", draftId);
        responseData.put("customerName", draft.getCustomerName());
        responseData.put("items", draft.getItems());
        responseData.put("totalAmount", draft.getTotalAmount());
        responseData.put("amountPaid", draft.getAmountPaid());
        responseData.put("amountCredit", draft.getAmountCredit());
        responseData.put("paymentMode", draft.getPaymentMode());
        responseData.put("verificationNotes", undecided ? "Choose payment before confirming." : verResult.getNotes());
        responseData.put("verificationStatus", draft.getVerificationStatus());

        String spokenSummary = draft.getCustomerName() + " ki " +
                pendingItems.stream().map(i -> i.getQuantity() + " " + i.getUnit() + " " + i.getProductName())
                        .collect(Collectors.joining(", ")) +
                ", Total bill is ₹" + draft.getTotalAmount() + (undecided ? ". Choose payment and confirm to save." : ". Please confirm to record the sale.");

        return ToolExecutionResult.builder()
                .success(true)
                .toolName("calculate_sale")
                .data(responseData)
                .message(spokenSummary)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 6. FINALIZE SALE (Atomic Execution with Authoritative SaleService)
    // ─────────────────────────────────────────────────────────────────────────────
    @Transactional
    public ToolExecutionResult finalizeSale(String shopId, String userId, String draftId) {
        return finalizeSale(shopId, userId, draftId, "");
    }

    @Transactional
    public ToolExecutionResult finalizeSale(String shopId, String userId, String draftId, String selection) {
        return finalizeSale(shopId, userId, draftId, selection, null);
    }

    @Transactional
    public ToolExecutionResult finalizeSale(String shopId, String userId, String draftId, String selection, BigDecimal amount) {
        if (draftId == null || draftId.trim().isEmpty()) {
            return ToolExecutionResult.builder()
                    .success(false)
                    .toolName("finalize_sale")
                    .errorCode("INVALID_DRAFT_ID")
                    .message("A valid sale draftId is required to finalize a sale.")
                    .build();
        }

        String normalizedDraftId = draftId.trim();
        PendingSaleDraft draft = pendingSales.get(normalizedDraftId);
        if (draft == null) {
            return buildMissingDraftError(shopId, normalizedDraftId);
        }

        // Preserve strict shop-level data isolation before consuming the draft
        if (!Objects.equals(draft.getShopId(), shopId)) {
            log.warn("Cross-shop draft access blocked: requestShop={}, draftShop={}, draftId={}",
                    shopId, draft.getShopId(), normalizedDraftId);
            return ToolExecutionResult.builder()
                    .success(false)
                    .toolName("finalize_sale")
                    .errorCode("DRAFT_NOT_FOUND")
                    .message("Pending sale expired or not found. Please speak the sale items again.")
                    .build();
        }

        String mode = draft.getPaymentMode();
        BigDecimal received = draft.getAmountPaid();
        if ("PENDING".equals(mode)) {
            if (!Set.of("CASH", "UPI", "KHATA").contains(selection)
                    || amount != null && (amount.signum() <= 0 || amount.scale() > 2
                    || amount.compareTo(draft.getTotalAmount()) > 0 || "KHATA".equals(selection))) {
                return ToolExecutionResult.builder().success(false).toolName("finalize_sale")
                        .errorCode("CLARIFY_PAYMENT").message("Choose payment before saving.").build();
            }
            mode = selection;
            received = "KHATA".equals(mode) ? BigDecimal.ZERO : amount == null ? draft.getTotalAmount() : amount;
            paymentVerificationService.verifyClaim(PaymentClaim.builder().shopId(shopId)
                    .customerName(draft.getCustomerName()).billAmount(draft.getTotalAmount())
                    .claimedAmount(received).paymentMode(mode).build());
        }

        // Atomic consume so concurrent confirm clicks / voice confirms execute at most once
        if (!pendingSales.remove(normalizedDraftId, draft)) {
            return buildMissingDraftError(shopId, normalizedDraftId);
        }

        if (System.currentTimeMillis() - draft.getCreatedAtMillis() > DRAFT_TTL_MILLIS) {
            auditLogService.updateConfirmation(draft.getAuditLogId(), "EXPIRED", null);
            return ToolExecutionResult.builder()
                    .success(false)
                    .toolName("finalize_sale")
                    .errorCode("DRAFT_EXPIRED")
                    .message("Pending sale draft has expired. Please calculate the sale again.")
                    .build();
        }

        try {
            // Build authoritative CreateSaleRequest
            List<SaleItemRequest> itemRequests = draft.getItems().stream()
                    .map(item -> SaleItemRequest.builder()
                            .productId(item.getProductId())
                            .productName(item.getProductName())
                            .quantity(item.getQuantity())
                            .unit(item.getUnit())
                            .unitPrice(item.getUnitPrice())
                            .build())
                    .collect(Collectors.toList());

            for (var line : draft.getItems()) {
                var current=productRepository.findById(line.getProductId()).orElseThrow();
                if (!shopId.equals(current.getShopId()) || !line.getUnit().equalsIgnoreCase(current.getUnit())
                        || !line.getProductName().equals(current.getName())
                        || current.getPrice().compareTo(line.getUnitPrice())!=0)
                    throw new IllegalArgumentException("Inventory changed. Review a fresh bill.");
            }
            CreateSaleRequest saleRequest = CreateSaleRequest.builder()
                    .draftId(UUID.fromString(normalizedDraftId))
                    .customerName(draft.getCustomerName())
                    .items(itemRequests)
                    .receivedAmount(received)
                    .paymentMode(mode)
                    .rawInput("Recorded via DukaanSaathi Voice Assistant")
                    .build();

            // Execute atomic sale inside existing authoritative SaleService
            SaleResponse savedSale = saleService.createSale(shopId, saleRequest);

            // Mark draft finalized so duplicate calls are safely rejected
            recordCompletedDraftState(normalizedDraftId, shopId, "FINALIZED");

            // Update audit log
            auditLogService.updateConfirmation(draft.getAuditLogId(), "CONFIRMED", savedSale.getId());

            log.info("Successfully executed atomic voice sale: id={}, total={}", savedSale.getId(), savedSale.getTotalAmount());

            Map<String, Object> data = new HashMap<>();
            data.put("saleId", savedSale.getId());
            data.put("bill", savedSale);
            data.put("totalAmount", savedSale.getTotalAmount());
            data.put("customerName", savedSale.getCustomerName());
            data.put("amountPaid", savedSale.getReceivedAmount());
            data.put("amountCredit", savedSale.getOutstandingAmount());
            data.put("paymentMode", savedSale.getPaymentMode());
            data.put("paymentStatus", savedSale.getStatus());
            data.put("transactionStatus", "CONFIRMED");

            return ToolExecutionResult.builder()
                    .success(true)
                    .toolName("finalize_sale")
                    .data(data)
                    .message("Sale recorded successfully for ₹" + savedSale.getTotalAmount() + ".")
                    .build();

        } catch (Exception e) {
            log.error("Failed to finalize sale: {}", e.getMessage(), e);
            auditLogService.updateConfirmation(draft.getAuditLogId(), "FAILED", null);
            return ToolExecutionResult.builder()
                    .success(false)
                    .toolName("finalize_sale")
                    .errorCode("TRANSACTION_FAILED")
                    .message("Could not confirm this bill. Check Sales and current stock before retrying.")
                    .build();
        }
    }

    public ToolExecutionResult cancelSaleDraft(String shopId, String draftId) {
        if (draftId == null || draftId.trim().isEmpty()) {
            return ToolExecutionResult.builder()
                    .success(true)
                    .toolName("cancel_sale")
                    .message("Sale draft cancelled.")
                    .build();
        }

        String normalizedDraftId = draftId.trim();
        PendingSaleDraft draft = pendingSales.get(normalizedDraftId);
        if (draft != null && Objects.equals(draft.getShopId(), shopId) && pendingSales.remove(normalizedDraftId, draft)) {
            recordCompletedDraftState(normalizedDraftId, shopId, "CANCELLED");
            auditLogService.updateConfirmation(draft.getAuditLogId(), "CANCELLED", null);
        }

        return ToolExecutionResult.builder()
                .success(true)
                .toolName("cancel_sale")
                .message("Sale draft cancelled.")
                .build();
    }

    private ToolExecutionResult buildMissingDraftError(String shopId, String draftId) {
        String state = completedDraftStates.get(draftId);
        if (state != null && state.startsWith(shopId + ":")) {
            String status = state.substring(shopId.length() + 1);
            if ("FINALIZED".equals(status)) {
                return ToolExecutionResult.builder()
                        .success(false)
                        .toolName("finalize_sale")
                        .errorCode("ALREADY_FINALIZED")
                        .message("This sale has already been finalized.")
                        .build();
            }
            if ("CANCELLED".equals(status)) {
                return ToolExecutionResult.builder()
                        .success(false)
                        .toolName("finalize_sale")
                        .errorCode("DRAFT_CANCELLED")
                        .message("This sale draft was cancelled. Please create a new sale if needed.")
                        .build();
            }
        }
        return ToolExecutionResult.builder()
                .success(false)
                .toolName("finalize_sale")
                .errorCode("DRAFT_NOT_FOUND")
                .message("Pending sale expired or not found. Please speak the sale items again.")
                .build();
    }

    private void recordCompletedDraftState(String draftId, String shopId, String status) {
        if (completedDraftStates.size() > 5000) {
            completedDraftStates.clear();
        }
        completedDraftStates.put(draftId, shopId + ":" + status);
    }

    // ─────────────────────────────────────────────────────────────────────────────
    // 7. QUERY SALES & METRICS
    // ─────────────────────────────────────────────────────────────────────────────
    public Map<String, Object> todayReport(String shopId) {
        var sales = saleService.getSales(shopId, "today", null);
        var revenue = new TreeMap<String, BigDecimal>(String.CASE_INSENSITIVE_ORDER);
        BigDecimal total = BigDecimal.ZERO, received = BigDecimal.ZERO, due = BigDecimal.ZERO;
        for (var sale : sales) {
            total = total.add(sale.getTotalAmount());
            received = received.add(sale.getReceivedAmount());
            due = due.add(sale.getOutstandingAmount());
            for (var item : sale.getItems()) {
                revenue.merge(item.getProductName(), item.getTotalPrice(), BigDecimal::add);
            }
        }
        var top = revenue.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed())
                .limit(5).map(e -> Map.of("name", e.getKey(), "sales", e.getValue())).toList();
        var low = inventoryService.getLowStock(shopId);
        return Map.of("kind", "report", "count", sales.size(), "total", total, "received", received,
                "due", due, "top", top, "lowCount", low.size(),
                "low", low.stream().limit(5).map(ProductDto::getName).toList());
    }

    public record StockDraft(String id, String shopId, String name, String unit, BigDecimal quantity, BigDecimal price,
                             String productId, BigDecimal previousPrice, long expires) {}

    public StockDraft prepareStock(String shopId, String name, String unit, BigDecimal quantity, BigDecimal price) {
        if (name.isBlank() || name.length() > 100 || unit.isBlank() || unit.length() > 24
                || quantity == null || quantity.signum() <= 0 || quantity.scale() > 3 || quantity.precision() > 12
                || (price != null && (price.signum() <= 0 || price.scale() > 2 || price.precision() > 12))) {
            throw new IllegalArgumentException("Specify a product, positive quantity, unit and selling price per unit.");
        }
        var matches = inventoryService.assistantMatches(shopId, name);
        var product = matches.stream().filter(p -> p.getName().equalsIgnoreCase(name)
                || p.getName().equalsIgnoreCase(ProductAliases.canonical(name))).findFirst().orElse(null);
        if (product == null && !matches.isEmpty()) throw new IllegalArgumentException("Please specify the exact inventory name.");
        if (product != null && !product.getUnit().equalsIgnoreCase(unit))
            throw new IllegalArgumentException("Please give the quantity in " + product.getUnit() + ".");
        return new StockDraft(UUID.randomUUID().toString(), shopId, product == null ? name : product.getName(),
                product == null ? unit : product.getUnit(), quantity, price, product == null ? null : product.getId(),
                product == null ? null : product.getPrice(), System.currentTimeMillis() + DRAFT_TTL_MILLIS);
    }

    @Transactional
    public ProductDto addStock(String shopId, StockDraft draft) {
        if (!shopId.equals(draft.shopId()) || draft.price() == null || draft.expires() < System.currentTimeMillis())
            throw new IllegalArgumentException("Stock review expired or missing price. Please repeat the request.");
        var existing = productRepository.findByShopIdAndNameIgnoreCase(shopId, draft.name()).orElse(null);
        if (!Objects.equals(draft.productId(), existing == null ? null : existing.getId())
                || existing != null && (!existing.getUnit().equalsIgnoreCase(draft.unit())
                || existing.getPrice().compareTo(draft.previousPrice()) != 0))
            throw new IllegalArgumentException("Inventory changed. Review the stock request again.");
        var request = ProductRequest.builder().name(draft.name()).quantity(draft.quantity())
                .unit(draft.unit()).price(draft.price());
        if (existing != null) request.category(existing.getCategory()).minStock(existing.getMinStock());
        commits.claim(shopId,"stock",draft.id());
        return inventoryService.createProduct(shopId, request.build());
    }

    public ToolExecutionResult querySalesSummary(String shopId) {
        SaleSummaryDto summary = saleService.getSummary(shopId);
        if (summary.getTransactionCount() == 0) {
            return ToolExecutionResult.builder()
                    .success(true)
                    .toolName("query_sales")
                    .data(summary)
                    .message("You have no sales recorded today.")
                    .build();
        }

        String msg = "Today you recorded " + summary.getTransactionCount() + " sale(s) totaling ₹" +
                summary.getTotalSales() + " (₹" + summary.getReceivedSales() + " received, ₹" +
                summary.getCreditSales() + " on credit).";

        return ToolExecutionResult.builder()
                .success(true)
                .toolName("query_sales")
                .data(summary)
                .message(msg)
                .build();
    }

    public ToolExecutionResult querySalesSummary(String shopId, String period) {
        String normalizedPeriod = (period == null || period.trim().isEmpty())
                ? "today"
                : period.trim().toLowerCase(Locale.ROOT);

        SaleSummaryDto summary;
        String periodLabel;
        switch (normalizedPeriod) {
            case "today":
                summary = saleService.getSummary(shopId);
                periodLabel = "today";
                break;
            case "week":
                summary = computeSummarySince(shopId, LocalDateTime.now().minusDays(7));
                periodLabel = "this week";
                break;
            case "month":
                summary = computeSummarySince(shopId, LocalDate.now().withDayOfMonth(1).atStartOfDay());
                periodLabel = "this month";
                break;
            case "all":
                summary = computeSummarySince(shopId, null);
                periodLabel = "overall";
                break;
            default:
                return ToolExecutionResult.builder()
                        .success(false)
                        .toolName("query_sales")
                        .errorCode("INVALID_PERIOD")
                        .message("Unsupported sales summary period '" + period + "'. Use 'today', 'week', 'month', or 'all'.")
                        .build();
        }

        Map<String, Object> data = new HashMap<>();
        data.put("period", normalizedPeriod);
        data.put("totalSales", summary.getTotalSales());
        data.put("receivedSales", summary.getReceivedSales());
        data.put("creditSales", summary.getCreditSales());
        data.put("transactionCount", summary.getTransactionCount());

        String msg;
        if (summary.getTransactionCount() == 0) {
            msg = "You have no sales recorded for " + periodLabel + ".";
        } else {
            msg = "For " + periodLabel + ", you recorded " + summary.getTransactionCount() + " sale(s) totaling ₹" +
                    summary.getTotalSales() + " (₹" + summary.getReceivedSales() + " received, ₹" +
                    summary.getCreditSales() + " on credit).";
        }

        return ToolExecutionResult.builder()
                .success(true)
                .toolName("query_sales")
                .data(data)
                .message(msg)
                .build();
    }

    private SaleSummaryDto computeSummarySince(String shopId, LocalDateTime since) {
        List<SaleResponse> sales = saleService.getSales(shopId, null, null);
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal received = BigDecimal.ZERO;
        BigDecimal credit = BigDecimal.ZERO;
        long count = 0;

        for (SaleResponse s : sales) {
            if (since != null && s.getCreatedAt() != null && s.getCreatedAt().isBefore(since)) {
                continue;
            }
            count++;
            if (s.getTotalAmount() != null) total = total.add(s.getTotalAmount());
            if (s.getReceivedAmount() != null) received = received.add(s.getReceivedAmount());
            if (s.getOutstandingAmount() != null) credit = credit.add(s.getOutstandingAmount());
        }

        return SaleSummaryDto.builder()
                .totalSales(total)
                .receivedSales(received)
                .creditSales(credit)
                .transactionCount(count)
                .build();
    }
}
