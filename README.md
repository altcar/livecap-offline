# LiveCap Offline v1.4.0

An installable Android app that shows live captions on screen and streams them to any device through Cloudflare Workers — no same-Wi-Fi requirement.

## What it is / what it uses

**Yes, it uses Android's built-in speech recognition.** The app calls `android.speech.SpeechRecognizer` with `EXTRA_PREFER_OFFLINE=true` and restarts it after each utterance. No cloud speech API is used by the app. For real captions you must install an offline speech-recognition language pack in Android settings (Settings → System → Languages & input → Offline speech recognition). The app reports this clearly if the pack is missing.

## Features

- **Caption-first modern UI**: large live caption card, status pill, one big record button.
- **Auto-start**: recording begins automatically when the app opens (toggle in Settings).
- **Remote sharing via `workers.dev`**: captions are POSTed to a Cloudflare Worker and viewers open a URL from anywhere:
  `https://livecap-share.hheylau.workers.dev/r/live`
  The viewer page is a dark, modern live-caption screen using Server-Sent Events.
- **Settings screen** for language, offline-only mode, battery saver, auto-start options, worker URL / room / token, LAN stream, local save, battery-optimisation exemption and test caption.
- **Local save option** (on by default): append-only, fsync'd JSONL journal in `/sdcard/Android/data/com.example.livecap/files/captions/`, crash/force-stop safe. Turn it off in Settings if you only want cloud sharing.
- **Battery care**: partial wake lock, on-device recognition, voice-gated battery saver mode, battery-optimisation exemption request.
- **Lockscreen-style control**: MediaStyle notification with working play/pause; home-screen widget and Quick Settings tile.

## Public relay endpoint

- Worker: `livecap-share.hheylau.workers.dev`
- Watch page: `https://livecap-share.hheylau.workers.dev/r/live`
- Stream events: `GET /r/live/events` (SSE)
- Publish: `POST /r/live/publish` with header `X-LiveCap-Token` and JSON `{"ts","kind","text","final"}`
- Debug: `GET /r/live/latest`
- Use any room name by changing `/r/live` to `/r/<room>` in both the app and the URL.

The publish token is a public demo token (`livecap-2026-public`) stored as a Worker secret. Change it in both the Worker and Settings for privacy.

## Live Transcribe-style features (v1.2.0)

- Languages include **English (UK), English (India) and Cantonese (Hong Kong)**, plus the earlier set. Default primary is en-GB, second language defaults to en-IN.
- **Bilingual mode** alternates recognition between the two selected languages.
- **Capitalise and add punctuation** to captions.
- **Sound-detected alert** from the recognizer's loudness signal.
- **Keep screen on** while captions are displayed.
- **Caption text size** setting.
- **Transcript history** with per-session list, copy and share.
- Auto-start, offline-only, battery saver, battery-optimisation exemption, local-save toggle and workers.dev sharing are all in Settings.

### What cannot be copied from Google's Live Transcribe

Google's app uses private/proprietary APIs and models. With only public Android APIs this app cannot reproduce:
- speaker diarisation / "Speaker 1, Speaker 2" labels,
- semantic sound classification (applause, doorbell, dog bark etc.) — only a loudness-based "sound detected" alert is possible,
- Google's specific on-device transcription model quality,
- hearing-aid amplification / private Samsung lockscreen widgets.

The UI and the feasible functional surface are reproduced; the proprietary internals are not.

## Why captions can be empty (v1.4.0 fix)

Android's built-in recognizer does **not** ship all languages offline. If the selected language has no offline pack, it returns `ERROR_LANGUAGE_UNAVAILABLE` (13) immediately and no words appear. v1.4.0 handles this:

- Tries other installed-style language tags in order (en-GB → en-US → en-GB → en-IN; zh-HK → zh-CN → zh-TW).
- If none work, switches to **network recognition** automatically (status shows what happened).
- Home screen has one-tap **Use online recognition** and **Speech settings** buttons.
- Settings has an "if offline pack is missing, try other languages then network" toggle.

Note: an emulator has no real microphone speech input, so captions will stay empty there even when recognition is configured correctly. Test on a real phone. For fully offline use, install the matching offline speech pack in Android Settings → Voice input / Languages.

## Tidy transcript (v1.3.0)

- Growing/partial hypotheses are no longer appended as separate caption lines. The app merges overlapping prefixes into a single evolving utterance, then writes/pushes only the stable final line.
- The home screen shows the **full accumulated transcript**, not just the last fragment.
- The saved JSONL contains one final line per stable utterance; history filters out system/interrupted events.
- The workers.dev viewer now uses the correct absolute SSE path and loads a de-duplicated transcript from `GET /r/<room>/transcript` before following new live events. Replay of old raw hypotheses was removed.

## Install

Download `livecap.apk` from the latest GitHub release:
https://github.com/altcar/livecap-offline/releases/latest/download/livecap.apk

Open it on the phone (allow "Install unknown apps") or run `adb install -r livecap.apk`.
Requires Android 8+ (API 26+).

## Validation hook

```
adb shell am broadcast -n com.example.livecap/.TestReceiver \
  -a com.example.livecap.TEST_CAPTION \
  -e secret livecap-validate-2026 -e text 'hello from the emulator'
```

This feeds a caption through the same save/stream pipeline as real recognition.

## Known limitations

- A true Samsung lockscreen widget is not available to normal APKs with public Android APIs; the MediaStyle lockscreen transport control is the supported equivalent.
- Real speech-to-text needs an offline language pack installed on the device.
- The Worker uses Workers KV, so a brand-new viewer sees the last 100 events immediately; live updates normally arrive within a second.
