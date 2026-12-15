# Size and performance (phase 9)

Measured on 16 December 2026 on the `LatestNewsTest` emulator (Android 15, x86_64, 1080×2400). The build was the release build with R8 and resource shrinking, signed with the debug key for testing. Memory and timings on a real Samsung phone will differ a little, but should be the same order.

## APK size

| | Size |
|---|---|
| APK file (signed) | 2.15 MB (2,145,778 bytes) |
| Download size (`apkanalyzer apk download-size`) | 1.7 MB |
| Code (`classes.dex`) | 2.70 MB unpacked, 1.35 MB packed |
| `resources.arsc` | 148 KB |
| Native libraries (4 CPU types; Compose graphics and DataStore) | 66 KB |

The target was 2–4 MB. This pass removed 140 KB. The app is English only, so library strings in other languages are left out (`localeFilters`). Library licence and version files are excluded too. Compose and Material 3 make up most of the code. Removing them would mean rewriting the app screens without Compose, which isn't worth 1 MB.

## Memory (PSS, from `dumpsys meminfo`)

| When | PSS |
|---|---|
| App open, feed showing, during and after its first refresh | 31–51 MB (Java heap 9 MB, native heap 17 MB) |
| 30 s after going to the home screen | 42 MB, and Android marks the process as cached |
| Background fetch with the app closed (job + widget redraw), peak | 31 MB |
| After the background fetch | 18 MB, cached (Android frees it when it needs the memory) |

Nothing stays running: after a job, the process is "cached" (process state 19) and holds no services, wakelocks or foreground notifications.

## Background work (`dumpsys jobscheduler`, logcat)

| What | Time |
|---|---|
| Morning fetch (6 topics, fetch + save + icons + widget redraw) | 1.4 s from job start to finish |
| Morning and 4-hourly fetch due at the same moment | One fetch, 4–9 s (slow emulator network); the second job sees fresh stories and stops |
| Widget redraw (hourly, or after a refresh) | 0.4 s, no job |
| App cold start to first frame | 0.9 s |

Two fixes came out of these measurements:

1. **Glance's 45-second session is gone.** Normally Glance keeps a background job running for about 45 s after every widget redraw, and the phone can't sleep while a job runs. With hourly redraws plus refreshes, that's about 20 minutes awake a day for nothing. The widget is now drawn once (`GlanceAppWidget.compose`) and handed straight to the home screen. Story taps and "See all" are ordinary links, so they don't need the session.
2. **No double fetch.** When the 4-hourly job and the morning job started together, both fetched every topic. The "fetched recently?" check now runs after any running fetch finishes. The morning job skips if stories are under 15 minutes old.

The emulator always counts as charging, so `batterystats` there gives almost nothing useful even with `dumpsys battery unplug`. Its estimate for a whole fetch was about 0.0001 mAh. The real check is a day of normal use on the phone: Settings → Battery should show Latest News near 0%.
