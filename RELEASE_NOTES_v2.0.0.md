LiveCap v2.0.0

Install: download livecap.apk and open it on your phone, or `adb install -r livecap.apk`.

Major change: default recognition engine is now high-accuracy Cloud Whisper.
- The app captures audio and sends 10 s WAV chunks to our workers.dev Worker.
- The Worker calls Cloudflare Workers AI `@cf/openai/whisper-large-v3-turbo` from its free daily allowance (no API key in the app).
- Returned text flows through the same tidy merge, local save and live streaming pipeline.
- Android's built-in recognizer remains available as a fallback (Settings -> Cloud Whisper checkbox).

Requires internet for the default engine. An emulator has no real speech input; test on a real phone.

Live page: https://livecap-share.hheylau.workers.dev/r/live
