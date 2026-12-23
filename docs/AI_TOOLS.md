# DukaanSaathi AI Business Tools

## Overview

The AI model operates exclusively through **controlled backend tools**. Sarvam can request five read or draft operations. The server alone can commit a sale after merchant confirmation.

All database mutations flow through authoritative Spring Data MongoDB services (`SaleService`, `InventoryService`, `CustomerKhataService`).

---

## Tool Catalog

### 1. `searchProducts(query)`
- **Purpose**: Looks up products in the authenticated merchant's catalog matching a name or synonym.
- **Authoritative Source**: `ProductRepository.findByShopIdAndNameContainingIgnoreCase(...)`
- **Output**: List of matching products with name, price, unit, and available quantity.

### 2. `checkInventoryAndPrice(productName)`
- **Purpose**: Checks the authoritative stock level and unit price of an item.
- **Zero-Data Rule**: If the product does not exist, returns `PRODUCT_NOT_FOUND` ("Rice is not currently available in your inventory"). Never invents stock or prices.

### 3. `searchCustomerAndLedger(customerName)`
- **Purpose**: Searches for registered customers and retrieves their outstanding Khata balance.
- **Authoritative Source**: `CustomerRepository.searchCustomers(...)`
- **Output**: Customer name, phone number, and ledger balance.

### 4. `calculateSale(customerName, items, paymentMode, claimedAmount)`
- **Purpose**: Authoritatively calculates subtotal, total bill, paid amount, and Khata credit.
- **Rules**:
  - Validates that quantity $> 0$.
  - Validates available stock $\ge$ requested quantity. Throws `INSUFFICIENT_STOCK` if stock is low.
  - Multiplies quantity by database unit price.
  - Passes payment details to `PaymentVerificationService`.
  - Generates a `draftId` and stores a pending sale draft awaiting merchant confirmation.
  - Emits an initial audit log record with `PENDING_CONFIRMATION` status.

### 5. `confirm_sale (merchant action only)`
- **Purpose**: Finalizes an approved sale draft into an atomic ledger transaction.
- **Authoritative Service**: `SaleService.createSale(shopId, createSaleRequest)`
- **Atomic Operations**:
  - Validates merchant authorization.
  - Decrements inventory stock.
  - Creates itemized `SaleItem` records.
  - Creates `Payment` record with verification status.
  - Records customer Khata transaction if credit was used.
  - Updates audit log status to `CONFIRMED`.

### 6. `querySalesSummary(period)`
- **Purpose**: Queries authoritative sales summary for today.
- **Zero-Data Rule**: If 0 sales occurred today, returns "You have no sales recorded today."
