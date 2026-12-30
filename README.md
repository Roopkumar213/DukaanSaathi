> Development baseline: [local setup](docs/DEVELOPMENT.md), [delivery backlog](docs/PHASE0_BACKLOG.md), and [AWS learning roadmap](docs/AWS_LEARNING_ROADMAP.md). Current feature claims below describe intent; see the baseline for known gaps.

# DukaanSaathi — Your Shop, Just Talk

[![Spring Boot 3.3.4](https://img.shields.io/badge/Backend-Spring%20Boot%203.3.4-brightgreen.svg)](https://spring.io/projects/spring-boot)
[![React 19](https://img.shields.io/badge/Frontend-React%2019%20+%20Vite%208-blue.svg)](https://react.dev/)
[![Sarvam AI](https://img.shields.io/badge/AI-Sarvam-orange.svg)](https://docs.sarvam.ai/api/getting-started/welcome)
[![Multilingual](https://img.shields.io/badge/Languages-11%20Indian%20Languages-indigo.svg)](#supported-languages)

**DukaanSaathi** is a voice-first AI operating assistant designed specifically for Indian kirana store owners and local retailers. It enables shopkeepers to speak naturally in their own mother tongue (Telugu, Hindi, Tamil, Kannada, Hinglish, etc.), understands everyday shop transactions, validates prices and stock against the authoritative database, presents instant confirmation cards, and executes atomic financial ledger updates.

---

## 🚀 Key Highlights

1. **Multilingual voice assistant**:
   - Supports 11 Indian languages with natural code-switching (e.g., *"Ramesh ki 1 kg rice ammanu"*).
   - Sarvam Saaras transcribes each turn, Sarvam 105B selects a shop tool, and Bulbul speaks the reply.
   - Stock, sales and Khata lookups use the authenticated shop’s MongoDB records.
   - Tap the microphone to start, tap again to send, or interrupt playback.
2. **Zero Dummy Data & Authoritative Pricing**:
   - The AI **never** invents prices, stock quantities, customer names, or mathematical totals.
   - All product prices (`quantity × database price`) and inventory deductions are computed strictly by backend services.
3. **Financial Safety & Interactive Confirmation**:
   - Spoken sales generate a visual review card with itemized breakdown and payment terms.
   - Sales are only committed to the database after merchant confirmation.
4. **Payment Verification & UPI Webhook Architecture**:
   - Strict separation between claimed payments and verified payments.
   - Gateway webhook endpoint (`/api/payments/webhook/upi`) with HMAC signature validation and idempotency protection against duplicate transactions.
5. **Audit Logging**:
   - Every financial voice operation is permanently recorded with spoken transcripts, recognized intents, database results, and status.
6. **Digital Khata & Billing Engine**:
   - Authoritative credit ledger, inventory tracking, POS billing, and optical invoice scanning.

---

## 📁 Repository Structure

```
DukaanSaathi/
├── .env.example                     # Environment variables template
├── docs/
│   ├── VOICE_ARCHITECTURE.md        # Voice session & audio pipeline architecture
│   ├── AI_TOOLS.md                  # Controlled backend business tools
│   └── PAYMENT_VERIFICATION.md      # Payment verification & UPI webhook spec
├── backend/                         # Spring Boot 3.3.4 (Java 21)
│   ├── src/main/java/com/dukaanai/backend/
│   │   ├── config/                  # WebSocket & security configuration
│   │   ├── controller/              # REST & Webhook controllers
│   │   ├── dto/                     # Data transfer objects
│   │   ├── entity/                  # MongoDB documents
│   │   ├── repository/              # Spring Data MongoDB repositories
│   │   ├── security/                # JWT & authentication filters
│   │   ├── service/                 # Authoritative business & AI services
│   │   └── websocket/               # VoiceSessionHandler (Sarvam voice bridge)
│   └── src/test/                    # Automated test suite (100% pass)
└── Frontend/                        # React 19 + TypeScript + Vite 8
    ├── src/
    │   ├── api/                     # REST API clients
    │   ├── components/              # Navigation, Header, UI components
    │   ├── context/                 # Auth context
    │   ├── hooks/                   # useVoiceSession (Web Audio & WebSocket)
    │   ├── i18n/                    # 11 Indian language translations
    │   └── pages/                   # AIAssistant, Dashboard, Sales, Khata, etc.
    └── package.json
```

---

## 🛠️ Getting Started

### Prerequisites
- **Java 21** and Maven 3.9+
- **MongoDB** replica set or Atlas cluster with transaction support
- **Node.js 20+**
- **Sarvam API key** for voice and chat. Set `SARVAM_API_KEY` in the project root `.env` or in the backend environment.

### 1. Backend Setup

The backend uses MongoDB exclusively. Registration, sales and repayments use multi-document transactions, so a standalone server is insufficient. For local development, run a single-node replica set from the project root with Docker installed.

```bash
docker compose up -d --wait mongo
```

The local URI defaults to `mongodb://localhost:27017/dukaansaathi?replicaSet=rs0`. For deployment, set `SPRING_DATA_MONGODB_URI` on the **backend** to your MongoDB connection string, including the database name. The database user needs permission to create collections and indexes. Keep credentials out of Git.

Existing data from earlier database engines is not imported automatically. Back it up and migrate it before switching an existing store. Starting with an empty MongoDB database requires registering a shop.


```bash
cd backend

mvn spring-boot:run
```

Set `AI_PROVIDER=sarvam` (the default) and restart the backend after changing the key. The default chat model is `sarvam-105b-conversations`. See [voice setup](docs/VOICE_ARCHITECTURE.md) for speech models, limits, and verification.

The Spring Boot backend will start on `http://localhost:8080`.

### 2. Frontend Setup

```bash
cd Frontend

# Install dependencies
npm install

# Start Vite development server
npm run dev
```

The frontend will run on `http://localhost:5173`.

---

## 🧪 Testing

Start the local replica set above or set `TEST_MONGODB_URI` to a dedicated MongoDB test cluster. Tests use the `dukaansaathi_test` database and insert test records.

Run the full automated test suite covering authoritative pricing, stock validation, UPI webhooks, idempotency, and zero-dummy-data guarantees:

```bash
cd backend
mvn clean test
```

---

## 🔒 Security Model

- `SARVAM_API_KEY` is strictly held on the backend and is **never** sent to the client browser.
- All WebSocket connections (`/ws/voice-assistant`) require a cryptographically verified JWT token.
- Multi-tenant data isolation ensures a shopkeeper can only query and modify their own shop's data.

Keep AI_PROVIDER=sarvam and SARVAM_API_KEY in the backend environment. Set GROQ_API_KEY as a backend secret and redeploy to enable Groq. Leave it blank to use Sarvam alone. Never expose these keys through Vite.

The assistant WebSocket uses Groq GPT-OSS 120B for advice and read-only routing, then tries 20B on model failures. Authentication or connection failures skip the second model and fall back to Sarvam. Affected models pause for one minute after rate limits or server failures. Sarvam handles speech and translation. Shop calculations and transaction confirmations remain in the backend.

Groq may receive typed or transcribed questions, a recent product name and up to four prior advice exchanges. The server does not include database results or pending bills in that history. Advice history expires after 15 minutes of inactivity or disconnect. Say "clear memory" outside a draft to reset it. Review provider data handling before enabling this with real customer information.

After deployment, ask "How can I attract customers?" followed by "Give me an example". Check Groq usage in its console. Then try"clear memory" and a read-only stock lookup.
## Assistant model configuration

Sarvam 105B handles the main plan. Sarvam also handles transcription and spoken replies. Set SARVAM_API_KEY on the backend.

For read-only recovery, the backend tries Groq GPT-OSS 120B when GROQ_API_KEY is present, then Gemini when GEMINI_API_KEY is present. GEMINI_MODEL defaults to gemini-3.1-flash-lite. Leave a provider key unset to skip it. Provider calls may use that account's quota or incur charges.

Recovery can send the current question, including names and amounts spoken by the user, and language to these providers. It does not send the stored chat, catalog, database results or draft. Recovery is disabled during pending transactions. Only validated reads or clarification requests are accepted. The server executes both parts of a paired read within the authenticated shop.
