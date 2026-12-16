# Plan: Latest News v1.2, YouTube videos

## Context
Version 1.1 (news headlines, app and widget) is on the reader's Galaxy A35. The next stage adds YouTube videos. The user wanted the reader's own YouTube recommendations, but no app can read those: Google removed the home feed and watch history from the YouTube API, and the only workaround (his login cookies inside the app) breaks YouTube's terms and puts his account at risk. So we agreed on the closest thing that's free and reliable.

**Decided with the user**
- **Videos from channels he watches.** The user looks at his YouTube History and home page and sends a channel list. Those are the starting channels. The app shows their newest videos. It uses YouTube's free channel feeds: no key, no sign-in, no Google Cloud project.
- **Video channels are their own list**, separate from news topics (what he watches isn't the same as his news topics). Managed in Settings.
- **Widget:** one or two videos; the rest in the app.
- **Small video pictures (thumbnails)** are wanted, the one exception to v1's "no photos".
- **No Shorts.**
- **No "Open YouTube" button.**

**Checked on 16 Dec 2026**
- `https://www.youtube.com/feeds/videos.xml?playlist_id=UULF<channel id without "UC">` returns a channel's latest 15 normal videos with no Shorts (F1: 15 videos, 0 Shorts; the plain channel feed had 7 Shorts in 15). Each entry has the title, published time, view count (`media:statistics views`) and a picture URL.
- The `mqdefault.jpg` picture (320×180) is about 9 KB.
- A channel link (`youtube.com/@Formula1`) turns into its channel id through `<link rel="canonical" href=".../channel/UC...">` near the top of the channel page. It needs a desktop User-Agent; the mobile one redirects to m.youtube.com.

## My calls (change any of them)
- **How many and how fresh:** videos from the last 7 days (14 if a channel is quiet), up to 10 in the app. Cache keeps up to 15 per channel; anything older than 14 days is dropped.
- **Best first:** score = recency + "doing well for this channel" (views compared with that channel's usual views, so big channels don't always win) + the feed's own order. Channels take turns (at most 2 per channel in the widget, 3 in the app), reusing the take-turns idea in `Ranker.forWidget`.
- **Opening a video:** a plain `ACTION_VIEW` of `https://www.youtube.com/watch?v=<id>`. The A35 has YouTube built in, so it opens in the YouTube app (browser if not).
- **Fetched with the news:** the same refresh (app open, 4-hourly, morning alarm). If videos fail, the news still counts as updated, and the reverse.
- **No new libraries.** Same `HttpURLConnection` + `XmlPullParser` + `org.json`; pictures decoded with `BitmapFactory` and downscaled before they go to the widget.

## Architecture (under `app/src/main/java/nz/morningnews/`)
- `data/Models.kt`: add `Channel(id, name)` and `Video(channelId, videoId, title, channelName, publishedAt, views, feedRank)`.
- `data/VideoSource.kt` (new): `interface VideoSource { suspend fun fetch(channel: Channel): List<Video> }`; `YouTubeRssSource` uses the existing `Http` interface from `data/NewsSource.kt`. It asks for the UULF feed first and falls back to the plain channel feed with `/shorts/` links filtered out.
- `data/AtomParser.kt` (new): parses YouTube's Atom feed (`yt:videoId`, `media:statistics`, `published`), the same way as `data/RssParser.kt`.
- `data/ChannelLink.kt` (new): turns a pasted link (`/@handle`, `/channel/UC…`, a video link) into a `Channel`. For `/@handle` it reads only the page's start until the canonical link, then stops.
- `data/VideoRanker.kt` (new): scoring and take-turns as above, pure Kotlin.
- `data/ArticleStore.kt` pattern → `data/VideoStore.kt` (`videos.json` via `AtomicFile`, with its own merge and prune rules like `CachePolicy`).
- `data/IconCache.kt` pattern → `data/ThumbCache.kt` (`filesDir/thumbs/<videoId>.jpg`, only for videos shown, pruned each refresh).
- `data/SettingsStore.kt`: add `channels` (JSON, like topics).
- `data/Refresher.kt`: after the topics, fetch channels (same 2-at-a-time gate), save, fetch missing pictures, then `onChanged()`. A video failure doesn't set `lastError`.
- `ui/FeedModel.kt` + `ui/FeedScreen.kt`: a Videos part, as designed in Figma.
- `ui/SettingsScreen.kt` + `ui/Dialogs.kt`: a "Video channels" section (list with Remove, "Add a channel" dialog where you paste a link).
- `widget/WidgetModel.kt` + `widget/NewsWidget.kt`: video row(s) as designed.
- Tests in `app/src/test/...`: `AtomParserTest` (saved real feeds as fixtures), `ChannelLinkTest`, `VideoRankerTest`, `VideoStore` policy test, `FeedModel` / `WidgetModel` tests for the video parts.

## Phases (each: ask before starting, test, then commit + push to `origin main`, no Claude attribution)
1. **Figma design → approval.** On page "v3 – refined", in v1.1 sizes: 2–3 options for the Videos part of the app (where it sits, and the row: picture with a play mark, title, "Channel · 2 hours ago"), the widget at 4×4 and 4×2 with one or two videos, and the Settings "Video channels" section with the Add-a-channel dialog. Nothing is coded until you pick.
2. **Fetch, parse, rank, store** with unit tests. Test channels until your list arrives. *Milestone: `gradlew test` passes; a debug build logs your channels' videos, best first.*
3. **Settings: video channels.** Starting channels = your list. *Milestone (phone or emulator): paste a channel link and it's added with its name; remove one; the list survives closing the app.*
4. **Videos in the app.** *Milestone: videos show with pictures; a tap opens the YouTube app; airplane mode still shows saved videos and pictures.*
5. **Videos in the widget.** *Milestone: on the A35 home screen at 4×4 and 4×2, the video row(s) show with a picture and open YouTube.*
6. **Check and release v1.2.** APK size (target still under 3 MB), memory and job time with videos (`docs/performance.md`), data per refresh. Bump to `versionCode 3`, `versionName "1.2"`, build with the same release key, update INSTALL.md (adding channels) and `docs/plan.md`. *Milestone: v1.2 installs over v1.1 with `adb install -r`, keeping his topics and widget.*

## Risks
- **The channel feeds aren't an official API**, and there have been short outages. Mitigations: the `VideoSource` interface, saved videos stay when a fetch fails, and parser tests on fixtures.
- **The no-Shorts (UULF) feed is undocumented.** Fallback: the plain channel feed with Shorts filtered out.
- **Adding a channel reads the channel page** (1–3 MB if read in full). It's done once per channel and stops at the canonical link. If YouTube changes the page, pasting a `/channel/UC…` link still works.
- **Widget picture size limit.** Home screens refuse large widget updates; pictures are downscaled to the size they're shown at, and only 1–2 are sent.
- **Not his real recommendations.** It's the channels you chose; to keep it feeling right, the list needs an occasional update in Settings.

## Verification
- `cmd /c "cd /d C:\Users\tanee\Documents\NewsWidget && .\gradlew.bat testDebugUnitTest assembleDebug"` with `JAVA_HOME=C:\Users\tanee\tools\jdk-21`.
- Emulator "GalaxyA35": app and widget screenshots at normal and largest font, airplane-mode check, a forced background job (`cmd jobscheduler run -f ...`) and a check that videos and "Updated" move.
- Phone-test steps for you after each phase; before installing on the phone, `adb devices -l` shows no emulator.
