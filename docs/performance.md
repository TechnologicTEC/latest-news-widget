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

## Version 1.2 (videos)

Measured on 16 December 2026 on the `GalaxyA35` emulator (x86_64, 1080×2340, 450 dpi), with signed release builds and the 14 starting channels. Both versions were built from their own commits (v1.1 from `7b015d8`).

### APK size

| | v1.1 | v1.2 |
|---|---|---|
| APK file (signed) | 2,073,900 bytes | 2,106,708 bytes (+33 KB) |
| Download size (`apkanalyzer apk download-size`) | 1.73 MB | 1.76 MB |
| Code (`classes.dex`, unpacked) | 2.70 MB | 2.76 MB |

Still under the 3 MB target. No new libraries.

### Memory (PSS, from `dumpsys meminfo`)

| When | PSS |
|---|---|
| App open, during the first refresh with videos (pictures arriving) | 40–54 MB, settling at 42 MB |
| 4-hourly job with videos (the process was still in memory from the app) | 44–48 MB |
| After the job | 44 MB, cached (process state 15); no wakelocks, and the next job is due in 4 hours |

### Time

| What | v1.1 | v1.2 |
|---|---|---|
| 4-hourly job, start to finish (`cmd jobscheduler run -f` with the clock moved 4 hours on) | 1.4 s (morning job) | 1 min 41 s |
| Refresh in the app | a few seconds | stories in a few seconds, then videos for about 2 minutes |
| App cold start to first frame (`am start -W`, 3 tries) | 0.9 s | 1.06–1.19 s |

Nearly all of the new time is waiting for YouTube. Channels are fetched 2 at a time. A channel that answers "503" is tried again after 2-second pauses, and channels that still failed get one more go, one at a time, after 5 seconds. In this job YouTube still refused 7 of the 14 channels. Those channels kept their saved videos, and the log said "7 channels updated, 7 failed". News is saved before the videos are fetched, so a job cut short still has the new stories.

### Data per refresh (`dumpsys netstats`, the app's uid, compressed)

| Refresh | Received | Sent |
|---|---|---|
| First after upgrading (14 channels and about 10 pictures) | 645 KB | 121 KB |
| Second, in the app | 459 KB | 109 KB |
| 4-hourly job | 456 KB | 98 KB |

About 200 KB of each refresh is the news. The rest is the 14 channel feeds, including YouTube's "503" answers and the tries after them. At about 7 refreshes a day (six 4-hourly, plus the morning fetch and app opens) that's about 4 MB a day, or 120 MB a month. On home Wi-Fi it doesn't matter. On mobile data it's noticeable.

### What this means

The phone now stays awake for about 2 minutes per refresh instead of a second or two, so about 12 minutes a day across 6–7 refreshes. That's about as much as the Glance session that the v1 pass removed. The fix, if it's needed, is to fetch videos less often than news, for example only when the saved videos are over 4 hours old, or only in the morning fetch and when the app is opened. Not done in v1.2.
