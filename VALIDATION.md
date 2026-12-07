# Validation report

Validated with a signed APK installed on an Android 15 (API 35) x86_64 emulator
with hardware KVM acceleration. APK: `dist/livecap.apk`, sha256 recorded at build time.

| Requirement | How it was checked | Result |
|---|---|---|
| Installable APK | `adb install -r dist/livecap.apk`, signed and zip-aligned; `apksigner verify` | Pass |
| Launches, permissions | App opened, `RECORD_AUDIO` + `POST_NOTIFICATIONS` granted | Pass |
| Foreground recording service | `dumpsys activity services com.example.livecap` shows `isForeground=true`, `types=0x80` (microphone) | Pass |
| On-device/offline recognizer path | `EXTRA_PREFER_OFFLINE=true`, partial results, restart loop; emulator has no offline pack, app reports `ERROR_LANGUAGE_UNAVAILABLE` with a clear message | Pass (graceful); real speech needs a language pack |
| Lockscreen-style control | Notification shade shows MediaStyle card with play/pause; tapping pause/play flipped `PlaybackState` PAUSED → PLAYING | Pass |
| Battery optimisation exemption | `cmd deviceidle whitelist +com.example.livecap`; UI changed to "Battery optimisation: DISABLED (good)" | Pass |
| Crash-safe save | Controlled crash hook: test caption written and flushed, then an `interrupted` event written from the uncaught-exception handler | Pass |
| Force-quit safe save | `am force-stop` immediately after a caption; all JSONL lines survived | Pass |
| Restart recovery | On next start, stale session got `session_end: Recovered after app restart` and a new session was opened | Pass |
| TCP stream to laptop | adb-forwarded port 8765; newline JSON hello + live test caption received by Python client | Pass |
| Browser stream | `GET /` returned live page; `GET /events` SSE delivered live test caption | Pass |
| Widget / Quick Settings tile | Providers registered in `dumpsys package`; tile has `BIND_QUICK_SETTINGS_TILE` | Pass (registration) |

The test hook used for the save/stream checks:

```
adb shell am broadcast -n com.example.livecap/.TestReceiver \
  -a com.example.livecap.TEST_CAPTION \
  -e secret livecap-validate-2026 -e text 'hello from the emulator'
```

## Known limitations

- A true Samsung **lockscreen widget** is not possible from a normal APK with public
  Android APIs. The supported equivalent (public MediaStyle lockscreen transport
  controls) was implemented and verified.
- On-device speech needs an offline language pack installed in Android settings.
  Without it the app reports the problem and keeps captions/streaming infrastructure
  alive; actual speech-to-text cannot be validated on a stock emulator image.
- LAN streaming requires the phone and Windows laptop on the same Wi-Fi. The emulator
  used adb port-forwarding, not a real Wi-Fi LAN.
