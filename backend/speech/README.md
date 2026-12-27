# Optional local speech recognition

The Spring backend can use multilingual faster-whisper Base for speech recognition on the same machine. This is an opt-in, review-only fallback. Sarvam still provides the planner and speech output. A full Sarvam outage can still prevent answers. Never expose the Python listener publicly.

1. In a Python virtual environment install `python -m pip install -r backend/speech/requirements.txt`.
2. Download the four model files (config.json, vocabulary.txt, tokenizer.json, model.bin) from [Systran faster-whisper Base](https://huggingface.co/Systran/faster-whisper-base/tree/main) to a local folder outside Git.
3. Run `python backend/speech/local_asr.py /path/to/model` in the same network namespace as the Java backend. Wait for `ready`. A container running in a separate namespace cannot use this loopback address.
4. Set `LOCAL_ASR_ENABLED=true` in the backend environment and restart the backend. Leave it unset to retain the Sarvam-only path. No Groq key is required.

The server accepts mono 16 kHz PCM16 on 127.0.0.1:18767, permits two in-flight requests and runs one CPU inference worker. It does not save audio. A missing or rejected realtime result triggers local recognition, then a Sarvam REST attempt if local recognition fails. Older non-streaming clients try Sarvam REST first. Local transcripts can be inaccurate. Local transcripts never go directly to the planner. The assistant pauses hands-free mode and shows an editable suggestion. Only a manually submitted text request enters the normal workflow.

For isolated evaluation, build the benchmark copy with both `--phase5` and `--phase5g`. In voice5c.py use `--phase5g --final-g --replay`, optionally with `--repeat` or `--force-local --review-test`. The forced outage switch exists only in the instrumented benchmark copy. The normal application has no bypass flag.
