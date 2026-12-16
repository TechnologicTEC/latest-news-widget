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

## Design decisions from the Figma review (supersede anything above)
Figma page "v4 – videos" (https://www.figma.com/design/tHfHSMABnJJNshSPfDQX1D), drawn at v1.1 sizes on an A35-sized screen (384 × 832).
- **App (chosen: "Videos · B · Panel at the top, 3 videos then More"):** a "Videos" panel straight under the header, before the news topics. It is neutral warm grey (`#F1EEE8`), with the heading "Videos" and a short underline in dark `#1A1A1A`, then "Newest from your YouTube channels" (14sp). It shows 3 video boxes, then an outlined "More videos (7)" button that shows the rest in place, up to 10 in all (my call; the button goes away once they're showing). Each video box matches a story box: title (16sp semibold), the channel on one line and the time ("2 hours ago") on the next (14sp), and the video picture on the right (104 × 58dp, rounded 8dp) with a small dark play mark.
- **Widget (chosen: "Widget · 1 · Videos mixed in with the stories"):** on the 4×4, videos are rows 3 and 6 of 6 (4 stories, 2 videos), so the first video shows without scrolling. On the 4×2, row 2 is the best video. A video row matches a story row: a dark "VIDEO" label (11sp bold), the title (2 lines max), "Channel · 2h ago" (4×4 only), and the picture (78 × 44dp) in place of the website tile.
- **Settings:** a "Video channels" section under "Your topics": one line on what it does, a row per channel (name, its link, an outlined "Remove" button), and a dark "+ Add a channel" button. The "Add a channel" dialog says "On YouTube, open the channel, tap Share, then Copy link. Paste the link here.", with a "Channel link" box and Cancel / Add buttons (Add is grey until something is pasted). If the channel isn't found it says so in red under the box. Remove asks first: "Remove “1News”? Its videos will no longer show." with Cancel / Remove.
- If there are no channels, or no videos yet, the Videos panel is left out of the app and the widget shows only stories.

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
1. **Figma design → approval.** *Done 16 Dec 2026: app option B and widget option 1 chosen (see above).* On a new page "v4 – videos" in the v3 style, in v1.1 sizes: 2–3 options for the Videos part of the app (where it sits, and the row: picture with a play mark, title, "Channel · 2 hours ago"), the widget at 4×4 and 4×2 with one or two videos, and the Settings "Video channels" section with the Add-a-channel dialog. Nothing is coded until you pick.
2. **Fetch, parse, rank, store** with unit tests. Test channels until your list arrives. *Milestone: `gradlew test` passes; a debug build logs your channels' videos, best first.*
   *Done 16 Dec 2026 (commit 427160a):* 117 unit tests pass; on the GalaxyA35 emulator a refresh saved 16 videos from the stand-in channels (FORMULA 1, 1News) and logged the best 4 with their pictures. *Found:* YouTube answered about half of the feed requests with a brief "503" (either feed, at random), so the source now goes round both feeds twice with 2-second pauses before giving up; with no internet it stops after one try of each. The channel page names its id about 870 KB in (not near the top); with compression that's about 70 KB downloaded, once per added channel.
3. **Settings: video channels.** Starting channels = your list. *Milestone (phone or emulator): paste a channel link and it's added with its name; remove one; the list survives closing the app.*
   *Done 16 Dec 2026:* the reader's 14 channels were found on YouTube and are the starting list (`StarterChannels`; "News24" is the Australian one, formerly Sky News Australia; "formula nation" is @FORMULA.NATION). On the GalaxyA35 emulator: a made-up link says it can't be found, "@1NewsNZ" was added as "1News" and its videos fetched, Remove asks first, and the list survives a restart. *Changes from the design:* under each channel's name Settings shows its "@name" (e.g. "@MattMorseTV") rather than "youtube.com/@name", which broke into pieces at large text; and with very large text the Remove button goes under the name, as the feed header's Refresh does. At most 20 channels. Videos are fetched 2 at a time separately from the news, so a slow YouTube doesn't hold up the stories. With 14 channels a refresh saved 136 videos; 1 channel in 14 still got "503" on all four tries once, and kept its saved videos.
4. **Videos in the app.** *Milestone: videos show with pictures; a tap opens the YouTube app; airplane mode still shows saved videos and pictures.*
   *Done 16 Dec 2026:* the Videos panel (option B) is under the header with the 3 best videos and "More videos (7)", which shows the rest in place. On the GalaxyA35 emulator a tap opened the video in the YouTube app, and in airplane mode after a restart the saved videos and pictures still showed under the "No internet" notice. *Changes from the design:* video titles stop at 3 lines with "…" (real YouTube titles ran to 5 lines and pushed the news off the first screen); with very large text the picture sits above the title. *Found:* YouTube answered 35–70% of feed requests with "503" on 16 Dec (bursts or spaced out alike), and one refresh lost 4 of 14 channels. So a refresh now saves the news first (the app stops saying "Getting new stories…" after a few seconds), then fetches videos; channels that still failed get one more go, one at a time, after 5 seconds (skipped when nothing worked, i.e. no internet). With that, a refresh got all 14 channels. Pictures are fetched before the videos are saved, so each video appears with its picture.
5. **Videos in the widget.** *Milestone: on the A35 home screen at 4×4 and 4×2, the video row(s) show with a picture and open YouTube.*
   *Done 16 Dec 2026:* the 4×4 shows story, story, video, story, story, video, and the 4×2 shows the best story and then the best video. The two videos come from two different channels, and only from the channels currently in Settings. With 1 video the 4×4's last row is a story. With no channels or no videos the widget is as before (5 stories, or 2). The row order is in `WidgetModel.rows()`, with 11 new unit tests (141 in all pass). Each picture is drawn at its shown size (219 × 124 px on a 450 dpi screen, about 106 KB) with its rounded corners and play mark built in (`VideoPictures`). Only the rows either size shows get a picture. On the GalaxyA35 emulator: both sizes showed the pictures; a video tap opened the YouTube app; at the largest font the picture keeps its size and the title wraps beside it; in airplane mode the saved videos and pictures still showed; a video with no saved picture showed the plain tile with the play mark. *Changes from the design:* the play mark is 20dp, a little smaller than the app's 24dp, to suit the smaller picture. If there are videos but no stories yet, the videos show instead of the "No stories" message. *Found:* on the emulator's launcher the 4×2 is only tall enough for 1½ rows, so row 2 (the video) needs a small scroll. Two-line story rows were cut off the same way before videos, because the row height comes from the text, not the 44dp picture.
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
