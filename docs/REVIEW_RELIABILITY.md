# DukaanSaathi · Isolated review

Local branch `codex/review-reliability` from `71c3dd8`. No production deployment or shop access. The master workflow can publish the backend to AWS. Keep this branch local until an approved rollout.

## Two-minute demo

Open [the replay](review-demo.html) in a browser with no network. It shows the recorded WebSocket answers alongside fixture counters. The counters illustrate the asserted initial and final state. This is a recording, not a live AI session. For a live local demonstration of the application logic, run the short command below. The model is a test double. Spring Boot, JWT, WebSocket transport, MongoDB and transaction commits are real.

1. Start with 99 kg rice at ₹50/kg and 10 kg sugar at ₹100/kg. Ask for the price of 2 kg rice. The answer is ₹100.
2. Ask “And what about 3 kg?” The test intentionally makes the planner repeat 2 kg. The server reconciles the latest measurement and returns ₹150.
3. Ask about 12 kg sugar. The answer is 2 kg short. These reads create no sale.
4. Draft 5 kg rice for Meena. The ₹250 bill remains open. Enter ₹150 cash and ₹100 due. Show the data assertion that Sales is empty before confirmation.
5. Confirm once. Rice drops to 94 kg. Repeat confirmation. The server rejects the old ID, and the database contains exactly one sale. The short command also races two buyers for the last 10 kg of sugar in another fixture and tries a cross-shop restock and a duplicate restock.

## Reproduce from this checkout

Use PowerShell from the **review worktree**. This machine already has Java 21, Maven 3.9.6, Python with pymongo, mongod 8.0.12 and Node. The paths below point to the local tooling outside the worktree. Elsewhere install the equivalents on PATH and omit the first two assignments.

```powershell
$env:MONGOD=(Resolve-Path ../mongo/mongodb-win32-x86_64-windows-8.0.12/bin/mongod.exe).Path
$env:MAVEN=(Resolve-Path ../../backend/.tools/apache-maven-3.9.6/bin/mvn.cmd).Path
$env:JAVA_TOOL_OPTIONS='-XX:ActiveProcessorCount=4'
python scripts/review.py
python scripts/review.py --all *> ../review4.log
python scripts/replay.py ../review4.log
Set-Location Frontend
node --experimental-strip-types --test tests/*.test.mjs
npm run build
Set-Location ..
$env:NODE_PATH=(Resolve-Path ../ui-review/node_modules).Path
node scripts/review-browser.cjs
```

The Python runner starts a temporary single-node replica on loopback port 27942, checks the process ID, removes provider settings from the child environment, runs Maven, then terminates that process and cleans up the temporary data directory. It needs the port free. Do not point Maven tests directly at a real database. Use a clean test environment without external configuration overrides. The browser check requires Playwright and Chromium. The local Playwright install was made outside the app with `npm install --prefix ../ui-review --ignore-scripts --no-audit --no-fund --offline playwright@1.64.1` using the existing cache. A fresh checkout also needs frontend dependencies installed and the corresponding Chromium browser. The browser test intercepts HTTP and WebSocket requests, uses synthetic identity and never connects to a real backend.

## Findings and fixes

The four initial handler tests failed on the baseline and passed after changes. They demonstrate specific failure mechanisms. Production traffic was not captured, so the exact cause of each reported screen is unproven.

| Reproduction | Mechanism and change | Verification |
| --- | --- | --- |
| Quote 2 kg, then 3 kg with a stale plan | The subject resolver carried the product but accepted the old quantity. A single explicit measurement now takes priority after the model chooses a one-item quote. Ambiguous multi-number requests still rely on planner correctness. | ₹100 → ₹150, Hindi and Telugu follow-ups, 12 kg sugar short by 2 kg. |
| Cash first, then amount and balance | An incomplete tender discarded the method. Keep incomplete slots separate from a confirmable tender, validate amount plus due against the draft, and preserve entered amounts when selecting a method. | ₹150 cash + ₹100 due on ₹250. Reject ₹120 + ₹100, accept a corrected ₹80 due as ₹170 received. One-turn and multi-turn tests. |
| Pending stock plus a model claim of success | Model advice could be shown as a receipt. With pending stock, advice returns the unsaved status and review card. An output check suppresses common unverified action claims, including on the HTTP fallback. Reports and draft audio no longer depend on a second generative translation. | Injected false completion produced “not saved” and sugar stayed at 10 kg. Confirmed restock replay and foreign-shop attempt left exactly 11 kg after one valid addition in another fixture. |
| Stale turn 6 after 7, then duplicate 7 | Partial transcripts were scoped, final events were not. The server tags replies and rejects old or duplicate turns, allowing chunks of the active recording. The client verifies socket and generation, invalidates on interruption and disconnects on a 22-second processing timeout. No automatic retry of writes. | Only one planner call. Chromium discarded the old reply and error, then timed out a silent request with no replay. Pure tests cover delayed cards, speech, previews, errors and receipts. |
| Duplicate checkout and competing last-unit sales | Voice checkout previously omitted the existing durable sale key. Pass the reviewed UUID, recheck product identity, unit and price inside the transaction and use the existing insert-only sale and inventory transaction. Restock and repayment claim a unique shop/kind/draft key in the same transaction. | A repeat confirmation was rejected. Concurrent independent requests produced one winner, one Mongo write conflict, zero remaining sugar and no additional sale on replay. |

## Architecture and changed files

- React and Capacitor share `Frontend/src/hooks/useVoiceSession.ts`, `turnGate.ts` and `pages/AIAssistant.tsx`. Typed input and remote speech transcripts use the authenticated socket. Local fallback transcripts require review. HTTP fallback lacks the socket draft context.
- Spring `websocket/VoiceSessionHandler.java` holds per-connection memory, side queries, payment slots and draft lifecycle. `service/ShopIntent.java` and `ShopToolSchema.java` supply conversation history, pending data and catalog names to the structured planner. The model chooses tools. Server checks evidence, authorizes by shop, resolves units and computes values. General conversation does not authorize a write. Confirmation requires a matching active card action or a separate explicit supported approval plus a confirm plan.
- `AiQueryService.java`, `BillMath.java`, `SaleService.java`, `VoiceBusinessTools.java`, `ShopDrafts.java` and `AssistantCommits.java` cover HTTP responses, per-line half-up paise rounding, stock, sale items, outstanding credit, repayments and replay protection. MongoDB holds shop-scoped products, customers, sales, inventory movements, audit and conversation records. No business write on a read or draft does not mean no history or audit metadata.
- Tests in `VoiceSessionHandlerTest.java`, `ReviewDemoTest.java`, `BillMathTest.java`, `Frontend/tests/turnGate.test.mjs` and the three scripts listed above. Additional existing suites exercise correction, cancellation, payment confirmation, negation, unrelated chat, localized inputs, stock lookup, shop isolation, injected provider failures, ASR interruption and fallback.

## Results

- Initial focused reproduction 4 failures out of 4. Final Maven verify 172 tests passed, 0 failed, 0 skipped. Includes 78 handler tests and 3 independent demo tests. Separate short demo rerun passed. These counts are engineering checks, not model accuracy.
- Frontend 10 tests passed. TypeScript and Vite production build passed with a chunk-size warning. Chromium passed replay navigation, two typed queries, out-of-order injections and the real timeout. Browser traffic was simulated. The authenticated Java WebSocket test used a real server and database with scripted Sarvam plans. The two suites were run separately.
- No paid requests, production records, real microphone, real model accuracy evaluation, Android build, live website or cloud tests. No provider fine-tuning.

## Migration and rollback after approval only

1. Back up a staging replica first. Verify transaction support and insert access. Pre-create empty `assistant_commits` with its default unique `_id` index before first use, especially on restricted or sharded deployments. No backfill, existing document rewrite or TTL required. Existing sale IDs remain readable. New assistant sales use the existing shop + UUID sale ID format. Check integrations that assume ObjectId. Review per-line rounding with fractional quantities.
2. Stage the backend before the web client. Validate current and older Android clients on staging. The new client accepts untagged replies only from servers without the protocol flag. Drain active drafts before rollout or rollback. Never auto-submit an interrupted checkout.
3. Roll back both client and backend to their previous artifacts if checks fail. Retain all committed business records, audit entries and replay keys. Reconcile uncertain outcomes in Sales, Activity and Khata before any retry. A rollback does not reverse real transactions. Disabling the new protections makes prior behavior possible again.

## Production gates

- Restrict wildcard WebSocket origins, replace query-string JWTs with short-lived connection tickets, redact query logs, revalidate authorization on long sessions and rotate previously disclosed credentials before deployment. Scope database permissions and secure model and history data with access, consent and retention policies.
- Add redacted correlation IDs, model and tool timings, timeout rates, stale drops, conflicts, duplicate attempts and commit reconciliation metrics. Alert on spikes and verify repeated failures, provider outages and replica failover under load.
- Drafts remain in memory and can disappear on reconnect or instance change. Add durable resumable versioned drafts, a receipt lookup for uncertain outcomes and a retention policy for replay keys. A timeout cannot undo a write already accepted. A rejected duplicate does not reissue a receipt. A new draft UUID represents a new operation.
- The advice output filter is heuristic and may miss novel claims or suppress legitimate chat. Pending stock favors review over unrelated advice. Validate live multilingual paraphrases, payment semantics and noisy speech on consented fixtures. Review preview safety, translated copy and confirmation language on real devices. Legacy sockets lack complete turn protection. Delayed server work can still finish and write history after disconnect. Do not certify broad accuracy or production readiness from these tests.
