# Validation report (v3.0.0)

Validated with a signed APK on an Android 15 (API 35) x86_64 emulator with KVM.

| Check | Result |
|---|---|
| Installed signed APK (`adb install -r`) | Pass |
| Recording starts automatically when app opens | Pass — foreground service with microphone type appeared without tapping record |
| Caption-first dark UI + Settings screen | Pass — both screens rendered and navigated |
| Built-in Android `SpeechRecognizer` offline path | Configured with `EXTRA_PREFER_OFFLINE=true`; emulator lacks the offline pack and app shows "Offline language pack missing" clearly |
| App → workers.dev publish | Pass — test caption appeared at `/r/live/latest` |
| workers.dev SSE live delivery | Pass — newly published event reached an open SSE stream in under 1s |
| Viewer page | Pass — `GET /r/live` returns dark live-caption HTML |
| Caption shown on main screen | Pass — status broadcast updated the large caption card |
| MediaStyle lockscreen controls | Pass (v1.0) — pause/play flipped PlaybackState |
| Crash / force-stop safe local JSONL | Pass (v1.0) — survived force-stop and controlled crash, recovered on restart |
| Settings contain worker URL, room, token, local-save toggle | Pass — all fields visible in Settings |
| en-GB, en-IN, zh-HK in language picker | Pass — all three visible; selecting en-GB persisted and showed on main screen |
| Bilingual, punctuation, sound alert, keep-on, text-size, history settings | Pass — all visible in Settings |
| Transcript history button | Pass — opens history screen |
| Tidy merging of growing hypotheses | Pass — 6 injected hypotheses (`Is`, `Is that`, `Is that for for`, ...) produced 4 final lines; local JSONL and home screen both tidy |
| Home screen shows full transcript | Pass — all accumulated final lines visible in the caption card |
| Worker SSE path fix + tidy transcript | Pass — viewer HTML uses `/r/<room>/events`; `/r/<room>/transcript` returned 4 merged lines for a fresh room |
| Empty-caption diagnosis | Confirmed on emulator: `SodaSpeechRecognizer: Failed to get language pack of required locale: error 13` for en-GB; app now falls through languages then network, and reached `Listening...` after fallback |
| One-tap online mode + speech settings buttons | Added to home screen; Settings fallback toggle added |
| Cloud Whisper engine | Worker `/asr` endpoint deployed with AI binding; app captured 10 s PCM, uploaded WAV, got `HTTP 200` and a text reply (empty because emulator has no speech input) |
| Cloud engine setting | "Cloud Whisper" checkbox added to Settings, default on |
| Real-speech ASR accuracy | Synthesized English speech uploaded to `/r/htmltest/asr`; Whisper returned the exact sentence |
| Viewer HTML functional test (not just 200) | Opened `/r/htmltest` in a browser, published the recognized caption, and confirmed `document.getElementById('log').innerText` contained the sentence via SSE |
| Offline engine build | sherpa-onnx 2.0.3 AAR native libs (arm64-v8a, x86_64), Java/Kotlin classes and SenseVoice model downloader all packaged; APK builds and signs |
| Offline runtime | Blocked: the Android 15 emulator OOM-died while loading the 237 MB model; needs a real arm64 phone for full verification |

Worker: `https://livecap-share.hheylau.workers.dev` (deployed on Cloudflare, KV binding `CAPTIONS`, secret `PUBLISH_TOKEN`, workers.dev subdomain enabled).

Known limitations: Samsung lockscreen widgets require a partner SDK; real captions need a device offline language pack.
