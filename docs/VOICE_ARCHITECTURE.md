# Sarvam voice and billing

Spring Boot reads `SARVAM_API_KEY` from its environment or a local project-root `.env`. Set `AI_PROVIDER=sarvam` on deployments. Never put the key in a Vite variable. The automated suite uses the local mock provider and simulated HTTP responses.

## One turn

1. The browser opens the authenticated `/ws/voice-assistant` socket and requests microphone permission on a user gesture. Microphone access requires HTTPS or localhost.
2. The browser sends 64 ms chunks of mono 16 kHz signed PCM with a turn ID and selected language. A pause, tapping Stop or reaching 25 seconds sends `audio_end`. The server caps a turn at 28 seconds.
3. Spring forwards audio to [Saaras v4 Realtime](https://docs.sarvam.ai/api/api-guides-tutorials/speech-to-text/realtime-streaming) over a server-authenticated WebSocket. Partial text is display-only. At the end of a turn, only the final transcript enters command processing. If streaming fails or a client omits the turn ID, the bounded recording goes to the WAV endpoint once. Typed turns skip transcription.
4. [Sarvam 105B Conversations](https://docs.sarvam.ai/api/token-factory/models/sarvam-105b) uses `/v2/chat/completions`. Indic-script questions are normalized to match English catalog entries and Latin-script customer names. The backend validates tool arguments and uses the shop ID from the signed session. See [shop operations](AI_TOOLS.md).
5. A sale produces a review card. Only the current session's explicit `confirm_sale` message can commit its draft. `cancel_sale` discards the draft. MongoDB transactions update sales, stock and Khata together.
6. [Bulbul](https://docs.sarvam.ai/api-reference/text-to-speech/convert) produces WAV audio via `/text-to-speech` for microphone turns. Text stays visible if speech synthesis fails.

Sarvam receives audio, requests and relevant shop answers for inference. Review provider data handling before using customer records. Speech and chat requests can incur charges. No local Python process is required.

## Verification

Run `mvn clean test` in `backend` with a MongoDB replica set. Run `npm run build` in `Frontend`. For a live check, register a test shop, add 25 kg of rice at ₹60/kg, ask for stock, then dictate a 2 kg credit sale. Check that the review card shows ₹120, that stock does not change until confirmation, and that the resulting stock and debt are 23 kg and ₹120.
