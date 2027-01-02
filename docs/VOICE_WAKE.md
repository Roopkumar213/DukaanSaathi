# Voice wake-up

Sign into your own shop and open Settings → Voice wake-up on each device. Choose a distinctive name and press **Set up voice wake-up**. Allow the microphone. Say the name twice, then “Hey” plus the name twice. Wait between prompts. When the listening bar appears, say either phrase and pause until the assistant microphone starts. Use **Stop conversation** in the assistant, or **Turn off** on the listening bar after leaving. Delete patterns from Settings to remove the name and sound templates.

The name is the display label. The detector matches what was recorded, so read each prompt exactly. It cannot check the spelling or authenticate the speaker. Other voices and recordings may trigger it. Enroll on the device you plan to use. Turn it off in private environments. Do not use a wake match as payment or transaction authorization.

The signed-in React workspace is shared by the browser and Android Capacitor WebView. Matching is local and opt-in. A 16 kHz audio stream is split into 20 ms frames, filtered for speech energy, converted to normalized spectral features and compared with both examples of each phrase via dynamic time warping. Only the label, opt-in preference and four feature sequences persist in local storage, scoped by user and shop. These are sensitive and accessible to scripts on the same origin. They are not sent to an AI provider. On a match the wake microphone closes before opening the existing voice assistant. Normal speech processing and conversation history apply from that point. Without a first request, automatic listening ends after 30 seconds.

## Limits

- Requires a secure browser context or Android WebView, an available microphone and foreground access. No lock-screen or background activation. Hidden documents, search, detail and product-entry routes pause the wake listener. While typing or viewing a modal, triggers are ignored. The active assistant uses its own microphone controls.
- Browser autoplay policies can require an explicit Enable action. A busy microphone may require reconnecting. The recognizer uses the existing Web Audio ScriptProcessor approach. Move sustained audio work to AudioWorklet for future performance improvements.
- Similar sounds, overlapping voices, room noise and changes in microphone distance or speaking speed can cause false matches or misses. Short common words are poor names. A whole command spoken together with the name may not trigger. Test real shop audio with consent, measure false activations per hour and missed triggers across speakers and devices, and profile battery usage before rollout.

## Reproduce from Frontend in PowerShell

Use Node 22, a Chromium installation for Playwright and Windows speech synthesis. Playwright must be available through Node resolution or NODE_PATH. Use a fresh temporary output directory. The scripts use one synthetic voice at four different speaking rates.

```powershell
$env:WAKE_AUDIO=Join-Path $env:TEMP ([guid]::NewGuid().ToString())
../scripts/wake-fixtures.ps1 -OutputDirectory $env:WAKE_AUDIO
node --experimental-strip-types --test tests/*.test.mjs
npm run build
node ../scripts/review-browser.cjs
npm run android:sync
$env:WAKE_DIST=(Resolve-Path android/app/src/main/assets/public).Path
node ../scripts/review-browser.cjs
Set-Location android
./gradlew.bat assembleDebug
```

The browser test uses synthetic audio through Chromium Web Audio, a simulated shop and intercepted WebSocket. The Android bundle check uses the same browser engine, not an Android device. The local Gradle build adds the existing machine-specific build tools override for 36.1.0. A debug APK has a different signing key from a published release. Use a separate test device or emulator.
