# Counter workflows

Deploy the backend and then the frontend together. The existing MongoDB connection stores shop-scoped buying details and approved correction names. No extra vendor key or scheduled job is required.

## Correct a draft

1. Start an unsaved bill with two items. Try “Change rice to two kg” or “No, two kilos of rice. Keep the oil.” If multiple lines match, name the exact product or tap the quantity.
2. Check the revised quantities and current prices. Select payment again and confirm the replacement bill. A rejected correction leaves the original unchanged. Do not confirm an incorrect draft.
3. For a preferred name, open the inventory product and expand **Voice correction name**. Approve a short English or transliterated name. Clear the name to remove it. Names apply to pending bill corrections. They do not change the speech provider or stored product name.

The voice parser handles a single quantity change at a time. It relies on the existing translation path for Indic-language speech. Use the quantity button for names containing digits. Saved bills cannot be edited here.

## Plan a purchase

Open **Inventory → Purchase planner**. Enter the actual wholesale price for a whole pack, its size in the product unit, and delivery time. Supplier and shelf life are optional. Review open orders and enter incoming quantities for the current plan. Leaving the panel discards these temporary quantities. Save pack details before asking “What should I buy with 500 rupees?”

The planner averages the sales rates of the last seven and up to 28 completed India-time days. It skips newly created items with less than seven days of history, items without buying details and items with no recorded demand. Thin sales records, store closures and prior stockouts can bias this estimate. Adjust expected demand manually for promotions or festivals.

The target covers delivery lead time plus the chosen horizon and minimum reserve, less on-hand and incoming units. Positive shelf life caps the target. The basket buys whole packs, prioritizing estimated days of coverage per rupee before reserves. This greedy heuristic is not a global optimum. A delivery warning compares today's stock with expected sales during lead time. Review actual arrival dates. No order or inventory change occurs.

## Review a close

Use **Reports → Close the day** or ask “Close the day.” Pick an Indian business date. Enter opening float, other cash in, expenses and withdrawals, refunds and the actual drawer count. The view adds cash received at checkout and separate cash repayments once. Review unmatched payments and mixed methods before treating the difference as final. A difference does not identify its cause.

For optional comparison, prepare a redacted CSV of successful receipts from one shop and day. Use exactly four columns, up to 1,000 rows and 500 KB. Use the full matching bill or repayment ID when available. Leave the second column blank when unknown.

    date,billId,reference,amount
    2026-12-24,,DEMO123,150.00

The file is read locally. A matching file row is advisory. Only a consistent provider-verified payment linked to a bill counts as verified in the checkout review. Unlinked receipts, duplicate references, and unmatched records need review. Cash counts and CSV results are temporary and never mark a payment paid, change Khata, or certify bank settlement.
