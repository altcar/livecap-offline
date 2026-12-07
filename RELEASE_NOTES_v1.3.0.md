LiveCap Offline v1.3.0

Install: download livecap.apk and open it on your phone, or `adb install -r livecap.apk`.

Fixes:
- Growing partial hypotheses are merged instead of being saved as separate caption lines. The JSONL now has one final line per stable utterance.
- The home screen shows the full accumulated transcript, not just the last fragment.
- workers.dev viewer uses the correct SSE path and loads a de-duplicated transcript from `/r/<room>/transcript`.
- Transcript history excludes system/interrupted events.

Live page: https://livecap-share.hheylau.workers.dev/r/live
