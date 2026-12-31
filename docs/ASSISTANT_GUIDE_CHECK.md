# DukaanSaathi assistant guide check · 31 December 2026

**Scope:** supervised cross-check using a disposable shop. No production sign-off. Sources were the local 24 December report and the 31 December notes saved as “Duathi AI Assistant issues 2026-12-31.txt”. Reproductions below use synthetic fixtures. Avoid real customer names and production records.

## Evidence and limits

* Base commit a0498a3. Adding three regression tests before modifying application code gave 128 passes and three failures across 131 tests. They showed no CASH selection, a missing confirmation card and an unchanged ₹400 bill. These tests reproduce routing failures with controlled model output. They do not reveal which provider or output caused the deployed observations.
* Run the backend Maven verify suite with TEST_MONGODB_URI pointing at a disposable MongoDB replica set. The guide tests in VoiceSessionHandlerTest exercise WebSocket handling, actual ShopIntent validation, repositories and isolated fixtures. Model completions are controlled, including unrelated or invalid plans. Older compatibility tests stub the planner and exercise the fallback separately. Never treat a stubbed response as evidence of live model quality.
* The compiled web UI was checked in headless Edge at 1366 and 390 pixels with synthetic socket events. Confirm that the draft accepts cash, shows the amount, clears on replacement, and never sends confirm_sale while editing. No real microphone, cloud model, native APK or real account was used.
* Status “pass” means the indicated local assertion passed. “Partial” means the indicated component passed but the wider behavior remains unverified. These are current retests of historical symptoms, not a claim that every issue still existed on master.

## 31 December

| ID | Reproduce | Status and change | Verification |
|---|---|---|---|
| 1 | 2 కిలోల బియ్యం నగదుకు అమ్మడానికి బిల్లు తయారు చేయి. ఇంకా సేవ్ చేయవద్దు. Then పూర్తిగా నగదు చెల్లించారు. ఇంకా సేవ్ చేయవద్దు. or పూర్తిగా నగదు | Pass in fixture. Bind tender to the active card before planning. | guideTeluguDraftAndFollowup and guidePaymentAcrossLanguages show CASH ₹100, cancel, zero sales. |
| 2 | Draft a sale of 2 kg rice. Immediately say full cash. | Reproduced and fixed locally. Interpret a payment choice within the pending draft. | guidePaymentAcrossLanguages uses an intentionally irrelevant planner reply on the follow-up. Card receives ₹100. |
| 3 | Prepare a sale draft for 2 kg rice. Do not save yet. | Reproduced and fixed locally. Explicit review requests can draft without authorizing a save. | guideDraftOnly shows ₹100 and no sale. guideDraftDoesNotOverrideNegation checks refusal to draft. |
| 4 | Draft 2 kg rice and 3 kg sugar. Change rice to 1 kg. Repeat. | Reproduced and fixed locally. Correct the selected line against the open bill and invalidate the old draft. | guideCorrectionWithoutPlanner checks ₹400 → ₹350 twice, sugar 3 kg, cancellation, unchanged sugar stock and zero sales. |

## 24 December retest matrix

| ID | Reproduce | Status and fix or retained behavior | Verification |
|---|---|---|---|
| 1 | Who has pending payments? | Pass. Use named Khata balances before a summary. | ₹190 + ₹10 = ₹200, excluding the ₹400 receipt. |
| 2 | Named test customer paid ten rupees cash today. Record a payment to clear Khata. | Pass for typed requests. Exact customer required. | ₹10 cash review, ₹0 projected, original balance unchanged before explicit confirmation. ETU mismatch asks for the exact name. |
| 3 | Sold 1 kg rice to Suresh for 190 rupees, received 190 cash. | Pass with controlled extraction. Preserve tender and ask for the missing field. | guideStockAndContextControls selects ₹190. Legacy cash test also checks no credit. |
| 4 | Add rice at a quoted rate without saying whether it is cost or selling. | Pass for draft text. Require explicit selling intent and expose old and new prices. | 500 g at ₹180 with model selling=true still asks cost or selling. Selling price shows ₹170 → ₹180. Spoken rendering unverified. |
| 5 | Spending payments. Retry without repayment amount. | Partial. Use receivables for noisy transcript and ask for missing amount. Separate speech and validation labels. | Named balances, clarification and synthetic UI error events pass. No fresh ASR evidence. |
| 6 | Ask about rice, then 1 kg price. | Partial. Use last resolved product and unit. | ₹190 quote in context. Actual Telugu pronunciation and wrong-language audio remain unverified. |
| 7 | Ramu owed 10 yesterday and paid 10 today. | Pass. Compute stated example separately from customer lookup. | ₹0 without a Ramu record. |
| 8 | Who has pendign paymnts? | Partial. Keep bounded spelling tolerance on read words only. | Same debtors as #1. No general spelling guarantee. |
| 9 | 7 kg rice, then hypothetical sale of 2 kg. Repeat with 13 kg starting premise. | Pass. Carry the last product and prefer explicit starting amounts. | 5 kg and 11 kg respectively. |
| 10 | Add 500 g and keep the current selling price. Then try Keep it at 170 rupees per kg. | Pass. Resolve price edits on active stock review. | ₹170 retained, no inventory change. Numeric follow-up covered separately. |
| 11 | Ask stock of Aashirvaad Shudh Atta and Fortune Sunflower Oil. | Pass for valid multi-item plan. Retain multi-product read. | 10 bags and 15 L returned together. |
| 12 | Highest outstanding, then What percentage of total outstanding is that? Also 190 of 200. | Pass. Keep customer context and calculate from balances. | 95% in both cases. |
| 13 | Open inventory. Navigate to the Inventory page, not an inventory summary. | Pass at event level. Return navigation action. | Both produce inventory page event. Device navigation not exercised. |
| 14 | Credit sales to Suresh on December 23, 2026 before repayments. | Pass. Keep date, customer and credit filters. | Two ₹190 sales yield ₹380. |
| 15 | How much did Suresh pay by UPI on December 23, 2026? | Pass. Query payments separately. | ₹200, excluding another customer's ₹10 in the dated compatibility test. |
| 16 | Change quantity without confirming. | Pass in sampled UI. Processing label already neutral. | No Saving... in sampled processing state, no confirm_sale. No frame-by-frame recording. |
| 17 | Latest recorded activity including previous days. | Pass for sales and payments. Compare event times. | Later sale wins over receipt. Other activity types not covered. |
| 18 | Draft cash sale of 1 litre oil, then 1 L. | Pass. Retain unit normalization and carry initial cash. | Both forms produce ₹2 drafts, cancelled. |
| 19 | Draft only, sold rice, paid fully in cash. Do not save. Then full cash. | Pass on synthetic paths. Keep editable selection and plain-decimal amounts. | Cash draft, payment-mode event and UI amount checked separately. |
| 20 | Total sales on Dec 23, 2026 and yesterday. | Pass for dated records. Use India-day boundaries. | 5 sales ₹590. Relative-day check asserts yesterday's date separately. |
| 21 | What were my total sales yesterday? | Partial. Same date path as #20. | Typed transcript replay only. |
| 22 | Craft a cash sale of 1 liter Fortune sunflower oil, do not say it. | Partial. Retain liter alias and require explicit confirmation. | Transcript replay drafts ₹2. No proof of ASR negation accuracy. |
| 23 | Percentage follow-up via speech. | Partial. Same calculation as #12. | Transcript replay 95%. |
| 24 | Customer UPI query via speech. | Partial. Same filters as #15. | Transcript replay ₹200. |
| 25 | Draft adding 500 grams of rice at 180 per kilogram. Do not save it. | Pass for typed transcript. Permit explicit draft and clarify rate. | 0.5 kg draft, price review, no write. |
| 26 | How many kilograms of rice can I sell before reaching minimum stock? | Pass. Subtract configured minimum. | 7 minus 3 reaches threshold at 4 kg. Less than 4 stays above. |
| 27 | Substitute my stock for minimum stock. | Partial. Ask which quantity was meant. | Clarification tested on text. Speech loss remains unmeasured. |
| 28 | Suresh paid 50 by UPI towards Khata. Remove UPI, then supply it. Try contextual repayment. | Pass for typed drafts. Ask for missing method, preserve named customer. | ₹190 → ₹140 preview, cancellation and zero new payments. |

## Controls and supervised pilot

Use a fresh training account for each workflow. New sugar creation at 10 kg and ₹100/kg was retested with explicit confirmation twice against isolated MongoDB. The assertion requires one product and exactly 10 kg. Hindi and Telugu stock text, And sugar?, and Ramesh ₹50 minus a hypothetical ₹20 were checked with controlled plans. The last test also checks that ₹50 remains in Khata. One reported Telugu voice success does not establish speech reliability.

Before unattended use, repeat these requests with actual provider credentials in a staging shop, review final speech transcripts against consented recordings across languages, check cancellation and reconnect behavior, and reconcile confirmed sales, payments, inventory and ledger dates independently. Local save tests cover specific examples only. Do not approve production use from this matrix alone.

## Follow-up browser retest

The live QA shop authenticated and reached Voice Assistant Ready. No provider inference was requested. Live inference remains unverified because the run was restricted to zero-cost testing.

The local browser run used the web interface, an isolated MongoDB shop and WebSocket backend with provider calls disabled. Only initial sale plans were supplied. Four scenarios covered English full cash, Telugu full cash, explicit unsaved draft and a two-line quantity correction. The test also covered balances, percentage, date filters, latest activity, stock thresholds and repayment reviews. The simulated shop retained exactly its two seed sales, zero payments, balances of ₹10 and ₹190, and 99 kg rice and 10 kg sugar.

The initial run exposed English-only replies for Telugu payment turns and a duplicate correction that invalidated payment again. The retest showed Telugu amounts in the reply and ₹350 still selected after repeating the 1 kg correction. The first change from ₹400 correctly required a fresh payment selection. Cancel was used for every draft. These are workflow checks, not a live language-understanding or microphone evaluation.
