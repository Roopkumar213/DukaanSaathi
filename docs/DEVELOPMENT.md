# Development baseline

Active code: `Frontend` (React/Vite) and `backend` (Spring Boot).
`backend/legacy_aws` is historical Python infrastructure, not this app's deployment.

## Fresh checkout

Install Java 21, Node 22.12+ in the Node 22 line, and Maven 3.9.x on PATH.
Use npm and `Frontend/package-lock.json` for reproducible CI installs.
The existing `mvnw` scripts reference an ignored `.tools` directory; they are
local convenience launchers, not portable Maven wrappers. Use installed `mvn`.

In `backend`: `mvn spring-boot:run`.
In `Frontend`: `npm ci`, then `npm run dev`.
Open http://localhost:5173; health is http://localhost:8080/api/health.
PowerShell users can use `npm.cmd` if script execution policy blocks npm.ps1.

Default backend: persistent H2 in `backend/data`, port 8080, mock AI and manual
payments. Health reports the selected AI provider. Mock is not live Gemini.
Backend settings come from process environment variables: copying the root
`.env.example` does NOT load it into Spring Boot. Never commit real secrets.
`AI_PROVIDER=gemini` and `AI_API_KEY` enable the provider; model IDs must be
validated against the account. Frontend `VITE_API_URL` is a public build-time
REST URL. Voice uses the REST origin by default. Set VITE_VOICE_WS_URL for a different WebSocket path or host.

## Checks

From Frontend: `npm ci` then `npm run build`.
From backend: `mvn --batch-mode --no-transfer-progress verify`.

Tests use `src/test/resources/application.yml`: in-memory H2, create/drop schema,
mock AI and test payment settings. Existing transactional tests create isolated
fixtures. Never inject cloud datasource credentials into these jobs. These
tests do not verify MySQL, browser audio or live provider interoperability.

Manual smoke test with a disposable shop: register, add a product, create a
partial-payment sale, verify stock/debt, record repayment, reload and compare.
Record outcomes; passing builds are not browser tests.

## Review process

One focused feature/fix per PR. Branch from merged main, run checks and use the
PR template. Owner reviews and merges; no automatic merge. Dependent work waits
for its prerequisite merge. Local and cloud smoke results are recorded separately.

Phase 0 uses a separate worktree from origin/main. Existing uncommitted voice
changes in the original workspace remain untouched and are excluded from this PR.
The earlier 26-test result included those changes: use the test count from the
exact reviewed commit instead of carrying that count forward.

## Known release blockers

Settings/history integration, invented OCR/mock values, false save-success
messages, reconciliation and concurrent transaction handling need work.
Public
uploads, permissive origins, schema auto-update and cloud voice routing also
need completion before public deployment. README feature claims are not proof
of production readiness.

## Production profile

Set SPRING_PROFILES_ACTIVE=prod alone and provide SPRING_DATASOURCE_URL
(MySQL JDBC URL), SPRING_DATASOURCE_USERNAME, SPRING_DATASOURCE_PASSWORD,
JWT_SECRET (a random secret of at least 32 UTF-8 bytes) and UPI_WEBHOOK_SECRET.
Provision the schema first. Production validates the schema at startup.
JWT_EXPIRATION_MS defaults to 86400000. Explicitly select AI_PROVIDER (mock or
gemini) and UPI_VERIFICATION_PROVIDER (manual, unavailable or upi). Gemini
requires AI_API_KEY. The health endpoint reports the configured providers.
Supply secrets from the deployment environment. Use HTTPS and route /api and
/ws/voice-assistant to Spring, including WebSocket upgrade forwarding.
