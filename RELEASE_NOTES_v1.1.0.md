LiveCap Offline v1.1.0

Install: download livecap.apk on your Android phone and open it (allow "Install unknown apps"), or run `adb install -r livecap.apk`.

What changed:
- Caption sharing now uses a Cloudflare Worker, so it is not limited to the same Wi-Fi.
  Watch live at https://livecap-share.hheylau.workers.dev/r/live
- Modern dark caption-first UI with a large live caption card.
- Recording starts automatically when the app opens (configurable in Settings).
- All options moved into a dedicated Settings screen.
- New option to turn local JSONL saving on/off; remote streaming works either way.

Still uses Android's built-in offline SpeechRecognizer (an offline language pack must be installed on the device).
