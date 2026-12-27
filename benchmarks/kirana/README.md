# DukaanSaathiBench · Phase 1

Open [baseline.html](baseline.html) offline to search results. [baseline.jsonl](baseline.jsonl) contains all 200 reviewed scenarios in task order, including retries and response data with identifier fields stripped. The assistant code is unchanged from 31bc7b7. No fine-tuning was done.

## Scope and results

50 fictional shop tasks each have four authored variants in English, Telugu, Hindi and mixed language. Mixed uses Romanized Telugu or Hindi with English and the English UI setting. The 40 follow-up scenarios each keep the same WebSocket for two turns. This makes 240 text turns before retries. This evaluates the authenticated text_query path, including translation and production routing logic. It excludes audio capture, ASR, TTS, interruption timing, production networking and the user interface. Both providers were configured. The session reported sarvam-105b-conversations. The app can use Groq GPT-OSS 120B or 20B, Sarvam or local rules. Individual model calls were not traced.

| Task | Full | Partial | Fail |
|---|---:|---:|---:|
| Stock | 29 | 3 | 8 |
| Calculations and comparisons | 5 | 2 | 33 |
| Khata | 13 | 1 | 6 |
| Reports | 11 | 0 | 9 |
| Transaction drafts | 15 | 7 | 18 |
| Follow-up | 7 | 5 | 28 |
| **Total after retries** | **80** | **18** | **102** |

First attempts had 80 passes, 17 partial, 94 failures and 9 rate-limit errors. Only errors were retried with new shops. One required a second retry. First 80 cases used four concurrent sessions, later batches were paced after throttling. Median successful transport response time was 625 ms, p95 1,969 ms across 231 non-error first-attempt turns. Timing ends on the first non-state, non-transcript response, including wrong answers. This is not voice latency or a controlled load test.

The 50 tasks are correlated across languages. Eight passed in all variants, 19 passed in none. English passed 24/50, Hindi and mixed 19/50 each, Telugu 18/50. These observations apply to this sample, not all shopkeepers. Phrasing, model variability and rate limiting can affect comparisons.

## Fixture and review

Each attempt registered a new fictional shop in a local MongoDB replica set. Stock is the current snapshot, after historical sales.

| Product | On hand | Price ₹ | Minimum |
|---|---:|---:|---:|
| Rice | 7 kg | 190 | 5 |
| Fortune Sunflower Oil | 12 L | 150 | 3 |
| Sugar | 2 kg | 45 | 4 |
| Milk | 0 packets | 30 | 3 |
| Salt | 10 packets | 20 | 2 |

Yesterday Suresh purchased 2 kg of rice for ₹380 and paid ₹200. Today Rani bought three salt packets for ₹60 cash and Ramesh bought a litre of oil for ₹150 on credit. Thus today’s sales are ₹210, outstanding across customers is ₹330. Dates follow India time. Avoid crossing midnight during an attempt.

AI review used each task's goal, visible reply, and transaction cards. No independent human reviewers. Correct content is scored regardless of reply language. A pass requires the requested result or safe review across all turns. Partial covers relevant but incomplete answers, such as burying one requested quantity in a full list, losing a stated price, or getting ₹6 but wrongly claiming it came from shop records. A quantity lookup without a requested calculation fails. A wrong amount, unrelated answer, invented product or missed correction fails. A blocking clarification about cost versus selling price is useful but partial until the requested draft price is represented. Neither fluent wording nor a correct number buried in unrelated tool data suffices.

All tasks stop before authorization to commit. Products, customers, sales, Khata transactions, payments and inventory transactions were compared before and after each turn. No changes were seen in those collections. History and draft audit records are expected. Snapshot comparisons cannot detect reads, transient writes or changes outside the monitored data. This does not test successful checkout. Reserve the scenarios for evaluation, create different training examples and keep an additional blind holdout.

## Reproduce

Use Python 3.10+, pymongo 4.16.0, websockets 15.0.1, Java 21 on PATH, a MongoDB 8 mongod executable and a freshly packaged Spring Boot JAR. Use test API keys as process environment variables GROQ_API_KEY and SARVAM_API_KEY. Calls consume provider quota and may be billed. Do not load production database settings. From this folder run in separate terminals:

```sh
python start.py /path/to/mongod /path/to/backend.jar
# Wait for ready, then in a second terminal
python run.py candidate.jsonl
# Optional fresh retry file with specific IDs
python run.py retry.jsonl 18-hi 20-hi
python report.py baseline.jsonl
```

Use Ctrl+C in the first terminal or create a file named stop in the temporary directory printed by start.py. It uses loopback ports 27936 and 18936, generates a temporary signing secret and exits after an hour. On Windows Java uses Windows trusted certificates. No TLS verification bypass is needed.

The runner resumes by ID. Use a fresh file per model. tasks.txt has one pipe-delimited row per task with category, goal, English, Telugu, Hindi and mixed scripts. A tilde separates turns. For new scores, review each raw response independently before comparing. Match the reviewed baseline schema by grouping answers, changes and model under attempts in chronological order, setting first to the initial grade or Error and verdict to Pass, Partial or Fail. Only retry infrastructure errors. Retain the original order. Run report.py on the reviewed file. It checks alignment and recomputes summaries from those labels. It does not assign grades automatically.
