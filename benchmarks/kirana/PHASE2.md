# DukaanSaathiBench · Phase 2

Open [the paired comparison](comparison.html) offline. Expand any task to inspect the prompts, replies and structured data for both builds. The [Phase 1 methodology](README.md) defines the fictional shop, scoring and original baseline. [Phase 2 results](phase2.jsonl) use the same reviewed format.

## What changed

The authenticated voice and text handler sends the original utterance to a JSON intent planner with the selected language, pending draft context, up to 60 product names and up to eight recent question and answer pairs. Each side is capped at 400 Java characters. This context is per socket and expires after 30 minutes of inactivity. Reconnects start fresh. Clearing memory does not erase the saved transcript.

Groq GPT-OSS is tried first, with Sarvam as the second planner. Server-side tools bind requests to the authenticated shop. They read fresh inventory, sales and Khata records and use decimal arithmetic for totals, unit conversions and comparisons. The planner has no commit operation. Sale corrections create a replacement draft with payment choices reset. A read can interrupt a draft without closing it. The new restock path requires an existing product match. Explicit payment and confirmation controls, legacy-only functions and unavailable or unsupported plans still use the older rules. The model can select the wrong operation or arguments. The system does not independently verify every natural-language claim.

No model weights were changed. Provider requests contain conversational context and catalog names. The benchmark uses only fictional data. Review the production data-sharing implications before deploying. The assistant is not a free-running agent. A plan selects one operation, which may require several lookups. Label localization is incomplete.

## Evaluation protocol

The revised build ran all 200 cases on fresh isolated shops using the same input file as Phase 1. Three concurrent workers each waited 1.6 seconds before a case and between turns. The initial build used a different concurrency pattern, so response times are descriptive. Neither benchmark measures microphone capture, ASR, speech playback or a production deployment. Live services can vary between runs. The provider used on each individual turn was not traced.

The final run excludes development trials, including a trial that revealed an invented product in a stock draft. Those observations influenced the general prompt and validations. This is a development benchmark, not blind evidence of generalization. Use a fresh, independently reviewed holdout before fine-tuning. Use different examples for training. The grades reflect AI review. No native-speaker review was conducted.

## Reproduce

Use the server instructions in README.md. Keep a fresh output file and retry only service errors, with any retries in separate files. Review each case against its goal. The grades file contains 50 groups of four letters, one per language in English, Telugu, Hindi, mixed order. P denotes full, L partial and F failed. These grades only apply to the recorded run. Generate new grades for future responses.

Run `python review.py grades.txt reviewed.jsonl raw.jsonl retries.jsonl` with the actual raw files in attempt order. It checks prompt alignment and removes identifier fields. Run `python compare.py` in this directory to regenerate the report from the saved baseline.jsonl and phase2.jsonl. It verifies matching prompts, turn counts and monitored changes. The grade order is Fail < Partial < Pass. Only full passes contribute to the completion rates.
