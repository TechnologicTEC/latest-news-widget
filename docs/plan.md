# Plan: Morning News Widget (Android)

## Context
One older, not-phone-confident person in NZ (Samsung Android) should wake up to fresh headlines on their home screen for the topics they care about (F1, Liam Lawson, US politics, farming, NZ politics, natural health). They glance, tap, and read, with no searching and no setup on their side. The constraints are firm: native Kotlin, free, no servers or accounts, sideloaded, and small with very little battery use. The folder `C:\Users\tanee\Documents\NewsWidget` is empty, so this is a new project. Android Studio and an SDK are installed (platforms 33/34, build-tools up to 36 rc). `gh` is logged in as TechnologicTEC, and the Figma connector works with a Full seat.

## Decisions
**From your answers**
- **Widget:** shows only a few stories (3 on the small size, 5 or 6 on the medium) in one mixed list. The best story is at the top, and each has a topic label. A plain **"See all stories"** button opens the app, where the feed is **grouped by topic**.
- **Region:** NZ edition (`hl=en-NZ&gl=NZ&ceid=NZ:en`) by default, with an optional per-topic region (NZ / US / UK / AU), e.g. US politics â†’ US edition.
- **GitHub:** a private repo. Commits and PRs carry **no Claude / Claude Code attribution** of any kind.

**My calls (change any of them)**
- **"Most relevant / popular" ranking:** Google News RSS has no popularity data, so I approximate it. Score = Google's own rank in the feed (relevance) + recency + **how many other outlets ran the same story**. That last part comes from matching similar headlines locally, so a widely covered story counts as "popular". The widget lets topics **take turns** (each topic's best story first, then second-best; never more than 2 from one topic), so it shows as many different topics as possible. Found in phase 3: on real feeds Google already merges duplicate stories, so the outlet count is usually 1 and quiet topics would otherwise fill the widget. Ranking is pure Kotlin with unit tests.
- **Topics** have a *name shown* ("Formula 1") and *search words* (`"Formula 1" OR F1`), which default to the name. Search words support Google's quotes / `OR` / `-exclude` operators. I'll pre-fill the 6 starter topics with tuned search words.
- **Freshness:** `when:1d`. If a quiet topic returns fewer than 3 stories, it retries with `when:3d`.
- **Storage (no Room):** topics and settings go in Preferences DataStore, which Glance already pulls in. Cached articles go in one small JSON file (`org.json` + `AtomicFile`, both built in), capped at 20 per topic, with anything older than 3 days dropped on every refresh.
- **Networking:** `HttpURLConnection` + `XmlPullParser` + `org.json`. No Retrofit, OkHttp, Room, image or serialization libraries. 10 s connect / 15 s read timeouts, at most 2 topics fetched at once.
- **Opening links:** a plain browser intent (no Custom Tabs dependency).
- **Navigation:** 2 screens switched with simple Compose state (no Navigation library).
- **minSdk 26** (Android 8), targetSdk latest stable. Follows the phone's font size; always light (see design decisions).
- **Package:** `nz.morningnews` (internal id, never shown). App label: "Latest News" (see design decisions).

**One challenge to the agreed approach: the morning refresh**
WorkManager alone can't fire at a set time. If the phone sits in deep Doze overnight, the job may wait until they pick it up, which defeats the point. Instead, a light **`AlarmManager.setAndAllowWhileIdle`** alarm, 75 min before the wake-up time (was ~40 min; see phase 7 below), enqueues an **expedited one-time WorkManager job**. This needs no special permission, no foreground service and nothing that keeps running; the alarm only wakes a short job. Everything else stays WorkManager: a periodic refresh every 4 h (network connected, battery not low), plus a refresh when the app is opened and data is over 1 h old. A boot / time-change receiver re-arms the morning alarm.

*Found in phase 7:* Android gives this kind of alarm a delivery window of up to 1 hour (`dumpsys alarm` shows `window=+1h`), so a 40-min lead could fetch after the reader is up. The lead is now 75 min, so stories are ready at least 15 min before the wake-up time. The periodic job is registered with `KEEP`, because re-registering it on every app start restarted its 4-hour countdown.

## Design decisions from the Figma review (supersede anything above)
Figma file: https://www.figma.com/design/tHfHSMABnJJNshSPfDQX1D (page "v3 â€“ refined").
- **Name is time-neutral:** "Latest News" (working title; the app is opened at any time of day, not only in the morning). Used as the app label, the feed title and the widget title. The *wake-up refresh* setting keeps its name, since that is about the morning fetch.
- **Light mode only:** the app always draws its light theme, whatever the phone's dark-mode setting. No dark styling. Large font must still work.
- **Website icons, no article photos:** each story shows its site's icon (from `<source url>` â†’ Google's free favicon service `https://www.google.com/s2/favicons?domain=<host>&sz=64`, ~1â€“2 KB, cached on disk once per site). Shown in a 64dp tile with a cream background on the right of each story. If the icon can't be fetched, the tile shows the site's first letter. No Bing feed and no photo downloads.
- **Topic colours:** a fixed palette of red, orange, teal, blue, green and purple (plus 2 spares). Each new topic takes the next colour automatically. Colours appear on the topic heading marker and heading text in the app, and on the topic label in the widget.
- **Widget (final, "White with colour strip"):** a thin strip of all the topic colours along the top; a white header with "Latest News", "Updated 6:12am" and a dark "See all" button that opens the app. Then a mixed list of the best-ranked stories: topic label in its colour, headline (2 lines max), "Source Â· 2h ago", and the website icon tile. **Small (4Ã—2): 2 stories, no source line. Medium (4Ã—4): 5 stories.** No refresh button on the widget.
- **App feed (final: "Compare Â· Option C revised (underline)" frame in Figma):** white page; a thin strip of all the topic colours at the very top; a header with "Latest News", the date, "Updated 6:12am" and a white outlined "Refresh" button. Stories are grouped by topic, each topic in a lightly tinted panel (the topic colour's tint, rounded 20dp). Each panel has the topic name in its colour (24sp bold) with a short thick underline (56Ã—5dp, rounded) in the same colour. Inside sit white story boxes that match the widget row: headline (20sp semibold), "Source Â· 2 hours ago" (16sp), and the website icon tile (64dp) on the right. "Settings" link at the bottom of the feed.
- **Settings screens:** as in v1 (topics list with Edit, Add a topic, wake-up time card, Edit-topic dialog with region buttons, wake-up time dialog), restyled to the chosen colours.

## Architecture (key files, under `app/src/main/java/nz/morningnews/`)
- `data/NewsSource.kt`: interface `suspend fun fetch(topic: Topic): List<Article>`. Its implementation is `GoogleNewsRssSource.kt` (URL builder, region map).
- `data/RssParser.kt`: XmlPullParser. Takes the title (with the " - Source" suffix stripped using `<source>`), link, source, pubDate (RFC 822).
- `data/Ranker.kt`: dedupe across topics, similar-headline clustering, scoring, per-topic cap.
- `data/ArticleStore.kt` (JSON cache) and `data/SettingsStore.kt` (DataStore: topics, regions, wake time, last-updated, last-error).
- `data/Refresher.kt`: one entry point that fetches all topics, merges, prunes, saves, and updates the widget. A topic that fails keeps its old stories.
- `work/RefreshWorker.kt`, `work/Scheduler.kt` (periodic, morning alarm, expedited), `work/MorningAlarmReceiver.kt`, `work/BootReceiver.kt`.
- `ui/FeedScreen.kt`, `ui/TopicsScreen.kt` (+ edit dialog, wake-time picker), `ui/theme/`.
- `widget/NewsWidget.kt` (Glance, `SizeMode.Responsive` with small â‰ˆ4Ã—2 and medium â‰ˆ4Ã—4), `widget/NewsWidgetReceiver.kt`.
- Tests: `app/src/test/.../RssParserTest.kt`, `RankerTest.kt`, `UrlBuilderTest.kt`, with real feed XML saved as fixtures.
- Root: `.gitignore` (keystore, `keystore.properties`, `local.properties`), `README.md`, `INSTALL.md`, `docs/plan.md` (a copy of this plan).

**Dependencies (all small):** Compose BOM (material3), activity-compose, glance-appwidget + glance-material3, work-runtime-ktx, datastore-preferences, junit. R8 + `shrinkResources` on for release.

## Phases and milestones (each one is testable on the phone, then committed and pushed)
1. **Figma design** â†’ your approval. In a new Figma file: the Feed screen (light + dark, plus a large-font variant), the Topics screen + edit-topic dialog + wake-time picker, the widget at small and medium sizes, and the "no internet, showing stories from 6:12am" state. The design rules: body 18sp+, 48dp+ targets, high contrast, plain words over icons ("See all stories", "Settings", "Remove", "Add a topic"). I'll share the link and screenshots and **wait for approval before any UI code**.
2. **Project setup.** Install the missing SDK platform via `sdkmanager`, then build Gradle with Android Studio's bundled JBR. `git init`, create the private repo with `gh repo create --private`, first push. *Milestone: an empty "Morning News" app installs over USB.*
3. **RSS fetch + parse + rank**, with unit tests on saved fixtures. *Milestone: `gradlew test` passes, and a debug build lists real headlines for the 6 starter topics.*
4. **Storage.** *Milestone: turn on airplane mode, reopen the app, and the last stories still show with "from 6:12am".*
5. **Feed screen** built to the approved design. *Milestone: grouped by topic with source + "2 hours ago"; a tap opens the browser.*
6. **Topics + wake-time screen.** *Milestone: add, edit, remove and set a region for a topic; set the wake time; the feed follows.*
7. **Background refresh.** *Milestone: I give you `adb` commands to force the periodic job and the morning alarm, and you check that "Updated" moves.*
8. **Glance widget.** *Milestone: add it on the Samsung home screen at both sizes; a tap opens the story, "See all stories" opens the app, and it shows correctly in dark mode and with large font.*
   *Found in phase 8:* a real home-screen cell is shorter than the Figma frames. On the Pixel emulator a 4×2 widget is about 223dp tall (Figma: 265dp) and a 4×4 about 460dp (Figma: 625dp). So the story list scrolls inside the widget: the 4×2 shows 1½ stories without scrolling and the 4×4 shows 3½. At the largest font the list scrolls further, and the header's status line can wrap to 3 lines so the time is never cut off. The widget opens at 4×4 and can be shrunk to 4×2. It redraws hourly (`updatePeriodMillis`) so "2h ago" stays right; fetching is still done only by the app's own jobs. Debug builds have a helper (`src/debug`) that pins the widget at 4×4 or 4×2 for emulator tests.
9. **Size and performance pass.** A release build (R8) and `apkanalyzer` give the APK size (target â‰ˆ2â€“4 MB). `adb shell dumpsys meminfo` checks RAM during and after a refresh. `dumpsys batterystats` / `dumpsys jobscheduler` confirm jobs run in seconds and nothing stays running. I report all the numbers.
   *Found in phase 9* (numbers in `docs/performance.md`): the release APK is 2.15 MB (1.7 MB download) after leaving out other languages' library strings and licence files. Glance normally keeps a job, and so the phone, awake for about 45 s after every widget redraw. The widget is now drawn once with `GlanceAppWidget.compose` and handed to the home screen, so a redraw takes 0.4 s and starts no job. The 4-hourly and morning jobs could both fetch when they were due together. The freshness check now runs inside the refresh lock, and the morning job skips if stories are under 15 minutes old.
10. **Signing + INSTALL.md.** The release keystore lives outside the repo and gets backed up. INSTALL.md covers building a signed APK; installing via "Install unknown apps" or USB from Android Studio; the 2027 developer-verification note (USB keeps working, free hobbyist account as the other route); Samsung battery set to **Unrestricted** and leaving the app off the "sleeping apps" lists; adding the widget; and installing updates over the existing app with the same key.

*Done in phase 10:* `scripts/make-release-key.ps1` makes the release key once, in `Documents\LatestNews-signing` outside the repo, with a random password. It writes the git-ignored `keystore.properties` that `app/build.gradle.kts` reads; without that file, release builds are unsigned. The script refuses to run if a key already exists. On the emulator, installing the signed release over a differently signed copy fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, so INSTALL.md tells you to uninstall the test version once. Version 1.0 (versionCode 1).

## Version 1.0 is out; version 1.1 is next

*Version 1.0 (16 December 2026) went well.* The signed release installed on the reader's Samsung over USB, the Samsung battery settings were done, and the widget is on the home screen. Two lessons went into INSTALL.md: check `adb devices -l` first (an emulator left running on the PC had taken the install), and an app set to Unrestricted is never offered in Samsung's "Never auto sleeping apps" list, which is fine.

*Version 1.1 (versionCode 2): smaller and tidier.* On the phone everything looked too big: the 4x4 widget showed about 2.5 stories and the app screen about 2. The phone it's for is a Galaxy A35 (1080 x 2340, density 450 dpi, about 384 x 832 dp), and there's now an emulator of it: `GalaxyA35` in Android Studio's Device Manager. Changes:
- App text: title 30 to 24sp, headlines 20 to 16sp, body 18 to 16sp, topic names 24 to 19sp, small print 16 to 14sp, buttons 20 to 16sp. Buttons and text boxes are 48dp tall (were 56dp), website tiles 48dp (were 64dp), and the gaps and panel padding are smaller.
- Widget text: headlines 18 to 15sp, topic labels 14 to 11sp, source line 14 to 12sp, "See all" 18 to 14sp; website tiles 44dp (were 64dp).
- The widget has a thin warm-grey outline (1.5dp) so it stands out on light wallpapers.
- After trying it on the phone: the app has more white space either side of the topic panels (22dp) and between topics (22dp), more coloured space around the story boxes inside each panel (16dp sides, 18dp bottom) and between stories (14dp). The widget's scroll bar now runs along the card's edge instead of over the website icons.
- On the A35 emulator the app now shows 5 stories per screen (was 2) and the 4x4 widget about 3.5 (was 2.5). Text sizes are still in sp, so they grow with the phone's font size setting.

*Version 1.2 (versionCode 3): YouTube videos.* Newest videos from 14 channels the reader watches, from YouTube's channel feeds (no Shorts, no sign-in): a Videos panel at the top of the app, 1–2 video rows on the widget, and "Video channels" in Settings. The plan, design and phase notes are in `docs/videos-plan.md`; size and timings in `docs/performance.md`. Also in 1.2: stories from formula1.com are left out. Google News dates a story by when it last saw the page change, and formula1.com keeps updating old pages (race-time guides, "Why the Canadian Grand Prix is special"), so months-old pages showed as "3h ago". On 16 Dec they were 63 of 100 items in the Formula 1 search and 25 of 31 for Liam Lawson. The other F1 sites report the same news. They're dropped after fetching (`SkippedSites`), and saved ones are removed: adding "-site:formula1.com" to the search made Google return Facebook, TikTok and unrelated stories instead. Other topics' sources looked current. If another site does the same, add it to `SkippedSites`.

## Risks
- **Google News RSS changes or blocks** (it's unofficial and its terms say personal use). Mitigations: the `NewsSource` interface, parser tests on fixtures, and a failure keeps the old stories without crashing.
- **Samsung battery management** may kill or delay background work. Mitigations: the Unrestricted setup step in INSTALL.md, the Doze-safe morning alarm, and refresh-on-open.
- **Overnight Doze delays.** The morning alarm may go off up to 1 h late. The 75-min lead time covers that.
- **Ranking is heuristic.** "Popular" is approximated from coverage; I'll tune it on real feeds in phase 3.
- **Redirect links** go through `news.google.com` first. That's fine in a browser but adds a short hop.
- **Keystore loss** blocks updates, so INSTALL.md stresses backups.

## Verification
- Unit tests: `gradlew test` (parser, URL builder, ranker, pruning).
- Manual checks on the phone after each phase (milestones above), using `adb` commands I'll give you.
- Release checks: APK size from `apkanalyzer`, meminfo and job timings from `dumpsys`, reported with numbers. Also run offline, dark mode and largest font size on the widget and both screens.
