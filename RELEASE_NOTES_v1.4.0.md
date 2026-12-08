LiveCap Offline v1.4.0

Install: download livecap.apk and open it on your phone, or `adb install -r livecap.apk`.

Why captions were empty: Android's built-in recognizer had no offline pack for the selected language (error 13), so it failed immediately.

New:
- Tries alternative offline languages (en-GB -> en-US, zh-HK -> zh-CN), then automatically switches to network recognition.
- One-tap "Use online recognition" and "Speech settings" buttons on the home screen.
- Settings toggle for this fallback behaviour.

Important: an emulator has no real speech input; test on a real phone. For offline use, install the matching offline speech-recognition pack in Android settings.
