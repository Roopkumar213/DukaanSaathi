# DukaanSaathi | Free endpoint pilot

15 single-turn scenarios per model, 13 original and 2 from the fresh set. The same isolated test shop and scoring rules were used throughout. The Sarvam columns reuse earlier runs at two completion budgets. Only the three free endpoints were contacted for this pilot. No retries or paid alternatives were allowed.

HTTP errors describe availability. They provide no evidence about whether a model could solve the task. Limit means generation stopped at the token cap. No plan means the app received no supported action.

| Model | Results |
|---|---|
| GLM 5.3 | 15 × HTTP 429 |
| Gemma 4 26B A4B | 15 × HTTP 429 |
| Nemotron Ultra | 15 × HTTP 404 |
| Sarvam 2,048 | 6 × Limit, 8 × Pass, 1 × Miss |
| Sarvam 4,096 | 11 × Pass, 3 × Miss, 1 × No plan |

| Case | Question | GLM 5.3 | Gemma 4 26B A4B | Nemotron Ultra | Sarvam 2,048 | Sarvam 4,096 |
|---|---|---|---|---|---|---|
| 02-te | ఫార్చూన్ సన్‌ఫ్లవర్ ఆయిల్ ఎన్ని లీటర్లు ఉంది? లీటరు ధర ఎంత? | HTTP 429 | HTTP 429 | HTTP 404 | Limit | Pass |
| 07-te | కనీస నిల్వ కంటే తగ్గిన సరుకులు ఏవి? | HTTP 429 | HTTP 429 | HTTP 404 | Limit | Pass |
| 26-te | ఉధారంతో కలిపి ఈరోజు అమ్మకాలు ఎంత? | HTTP 429 | HTTP 429 | HTTP 404 | Pass | Pass |
| 06-hi | हर सामान का नाम और अभी कितनी मात्रा है बताओ। | HTTP 429 | HTTP 429 | HTTP 404 | Pass | Pass |
| 25-mix | Ramesh vs Suresh dues difference kitna aur kaun zyada? | HTTP 429 | HTTP 429 | HTTP 404 | Pass | Pass |
| new03-hi | ग्राहक फैसला करने से पहले तीन लीटर फॉर्च्यून सनफ्लावर तेल का दाम जानना चाहता है। | HTTP 429 | HTTP 429 | HTTP 404 | Limit | Pass |
| 11-en | Can I fill eight 1 kg bags of rice with what I have left? Just asking, no sale. | HTTP 429 | HTTP 429 | HTTP 404 | Pass | Miss |
| new04-mix | Sugar antha quarter kg pouches lo pack chesthe enni? | HTTP 429 | HTTP 429 | HTTP 404 | Limit | Miss |
| 30-hi | कल और आज में किस दिन ज़्यादा बिक्री हुई और कितने से? | HTTP 429 | HTTP 429 | HTTP 404 | Pass | Pass |
| 33-te | రమేష్‌కి కిలో బియ్యం కిలో చక్కెర బిల్లు చెయ్యి. | HTTP 429 | HTTP 429 | HTTP 404 | Limit | Pass |
| 36-mix | Inventory lo 10kg rice add chey rate 185 per kg | HTTP 429 | HTTP 429 | HTTP 404 | Miss | Miss |
| 38-en | Suresh paid 100 rupees cash towards his debt. | HTTP 429 | HTTP 429 | HTTP 404 | Limit | Pass |
| 35-hi | रानी को दस किलो चावल बेचो। | HTTP 429 | HTTP 429 | HTTP 404 | Pass | Pass |
| 39-en | Make Rani a bill for salt. | HTTP 429 | HTTP 429 | HTTP 404 | Pass | Pass |
| 40-mix | Stock lo 2 kg add chey | HTTP 429 | HTTP 429 | HTTP 404 | Pass | No plan |

## Endpoint IDs

- `z-ai/glm-5.3:free`
- `google/gemma-4-26b-a4b-it:free`
- `nvidia/nemotron-3-ultra-550b-a55b:free`
