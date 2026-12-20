# Delivery backlog

Completion requires owner review and merge, not just code.

| Milestone | Status and acceptance |
|---|---|
| 0.1 Repository baseline | This PR: active app, startup, limitations, preserved local work |
| 0.2 PR checks | This PR: frontend build/backend verify; hosted checks must pass |
| 0.3 Test baseline | This PR documents existing isolated H2 fixtures; no cloud credentials |
| 0.4 Configuration | Next PR: environment wiring, explicit production profile, fail-fast configuration tests, aligned REST/voice endpoints |
| 1 Reliability | Pending: save/error handling, no fabricated values, Settings/history/activity |
| 2 Business integrity | Pending: migrations, prices, concurrency, idempotency, payment allocation, permissions |
| 3 Core completion | Pending: billing, Khata, invoices, returns, reports |
| 4 Voice | Pending: live multilingual verification and confirmed mutation tools |
| 5 Purchases | Pending: suppliers, costs, reliable OCR and spreadsheet import |
| 6 Finance | Pending: expenses, cashbook and profit |
| 7 Payments | Pending: provider integration, reconciliation and loss prevention |
| 8 Stock lifecycle | Pending: barcode, batch, expiry, hardware |
| 9 Platform | Pending: offline/sync, recovery, employees, notifications, localization |
| 10 Pilot | Pending: five shops, reconciliation, restore drill and launch approval |
| 11 Differentiation | Pending: measured business advice and forecasting |
| 12 Expansion | Pending: storefront, branches, delivery and subscriptions |

For each feature: acceptance criteria, focused branch, implementation, relevant
tests, local smoke evidence, PR, review fixes, owner merge, then cloud validation
when a development environment exists. Do not mix unfinished local voice work
into infrastructure or configuration PRs.

Branch protection is a separate repository setting: after checks first run,
require `Frontend build` and `Backend tests and package` before merging main.
No repository protection settings are silently changed by this PR.
