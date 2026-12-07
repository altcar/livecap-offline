LiveCap Offline v1.2.0

Install: download livecap.apk and open it on your phone (allow "Install unknown apps"), or `adb install -r livecap.apk`.

New in v1.2.0:
- Languages: English (UK), English (India), Cantonese (Hong Kong), plus the previous set. Default is en-GB.
- Bilingual mode: alternate between two selected languages.
- Capitalise + punctuation, sound-detected alert, keep-screen-on, caption text size.
- Transcript history with copy and share.
- All of these live in the Settings screen.

Still uses Android's built-in offline SpeechRecognizer (install an offline language pack on the device). Captions stream to https://livecap-share.hheylau.workers.dev/r/live

Not possible with public Android APIs: Google's speaker labels, semantic sound classification, proprietary model quality, hearing-aid amplification.
