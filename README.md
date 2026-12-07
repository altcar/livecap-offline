# LiveCap Offline — installable Android live-caption recorder

An installable, signed APK that:

- captions speech **on-device** using Android's built-in `SpeechRecognizer` with
  `EXTRA_PREFER_OFFLINE=true` (no cloud, no SIM/data needed while recording),
- keeps a **crash / force-stop safe** append-only JSONL journal in
  `/sdcard/Android/data/com.example.livecap/files/captions/`,
- **streams captions live** to a Windows laptop over the same Wi-Fi (browser page or
  PowerShell client),
- exposes **one-tap recording** from a home-screen widget, a Quick Settings tile, and
  a lockscreen media-style notification,
- can **disable battery optimisation** for itself through the standard system dialog,
- has a **battery saver mode** that gates the recognizer with a cheap microphone energy
  detector instead of running it continuously.

Build output: `dist/livecap.apk` (signed with the local key in `keystore/livecap.jks`).

## Install

Download the signed APK from the latest release:
https://github.com/altcar/livecap-offline/releases/latest/download/livecap.apk

Then on the phone (or over adb):

```
adb install -r livecap.apk
```

Requires Android 8+ (API 26+), tested on API 35.

## First-time setup (important for offline speech)

1. Open the app and grant **Microphone** and **Notifications**.
2. Open **Settings → System → Languages & input → Languages → Offline speech recognition**
   (wording varies by Samsung/One UI) and download the language pack matching the
   selected language. Without this, Android's built-in recognizer may fall back to a
   network service or return `ERROR_NETWORK` — the app keeps retrying and still saves
   everything it receives.
3. Tap **Remove battery optimisation** and approve the system prompt. This keeps the
   service alive in Doze and with the screen off.
4. Select a language, then press **Start recording** (or use the widget/tile/lockscreen
   play button).

## Lockscreen / one-tap controls — honest scope

Android's public SDK does **not** allow a third-party app to place a widget on the
Samsung lockscreen. That facility existed only in Samsung's partner/SDK programmes and
is not available to regular installed APKs. What this app implements instead is the
supported equivalent:

- a **MediaStyle foreground notification** with public lockscreen visibility and
  play/pause/stop transport controls — on Samsung this appears on the lockscreen and
  responds without unlocking,
- a **home-screen widget** (1x2) with a single Record/Stop button,
- a **Quick Settings tile**.

If you need a true Samsung lockscreen widget you must ship through Samsung's
partner programme / find a Samsung-specific API available to your app; that cannot be
done with a plain APK built from public Android APIs.

## Live streaming to a Windows laptop

Same Wi-Fi network. The app shows the phone's IP in the main screen.

**Option A — browser (nothing to install):**

```
http://<phone-ip>:8766/
```

The page uses Server-Sent Events and shows each final caption as it arrives.

**Option B — PowerShell:**

```
powershell -ExecutionPolicy Bypass -File windows\live-caption.ps1 -PhoneIp <phone-ip>
```

**Option C — raw TCP:** port `8765`, newline-delimited JSON:
`{"ts":"...","kind":"final","text":"...","final":true}`.
On a new connection the last 50 lines of the current session are replayed.

Windows Firewall may prompt to allow the network; allow private networks.

## Battery behaviour

- On-device recognition avoids microphone audio being sent to the cloud.
- Only a **partial** wake lock is held, with a timeout that is refreshed on results;
  no screen wake lock is ever used.
- **Battery saver mode** keeps a lightweight `AudioRecord` RMS detector between
  utterances and only starts the recognizer when voice is detected; it also disables
  throttled partial-result writes.
- Every flushed line is small and synchronous, so there is no large background batch
  job draining the battery.

## Crash / force-stop safety

Each result is written with a fresh `FileOutputStream` that is flushed and `fsync`ed
before any UI update or network send. `current.txt` points at the active session; on
the next start a stale session is closed with a `session_end` event. The app also
flushes from its uncaught-exception handler, `onDestroy` and `onTaskRemoved`.

## Validation hook

To exercise the save + stream path without an offline speech pack:

```
adb shell am broadcast -n com.example.livecap/.TestReceiver \
  -a com.example.livecap.TEST_CAPTION \
  -e secret livecap-validate-2026 -e text 'hello from the emulator'
```

Then check the JSONL file and the TCP/SSE clients.
