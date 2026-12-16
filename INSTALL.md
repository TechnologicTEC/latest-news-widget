# Installing Latest News

These steps are for the person setting the app up (you), not the reader. They cover making the signing key once, building the app, putting it on the Samsung phone, the phone settings that keep the morning news arriving, adding the widget, choosing the YouTube channels, and installing updates later.

Everything runs in PowerShell on this PC, from the project folder:

```powershell
cd "$env:USERPROFILE\Documents\NewsWidget"
$env:JAVA_HOME = "$env:USERPROFILE\tools\jdk-21"   # wherever your JDK 17+ is
```

## 1. Make the release key (once only)

Android only installs an update if it's signed with the same key as the app already on the phone. So the key is made once and kept for as long as the app is used.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\make-release-key.ps1
```

This makes the folder `Documents\LatestNews-signing` with two files:

- `latest-news-release.jks`: the key.
- `keystore.properties`: where the key is, and its password, a long random one the script makes up and never shows.

It also puts a copy of `keystore.properties` in the project folder so builds can find the key. That copy is never committed to git. The key folder is outside the project, so it never ends up on GitHub.

**Back up the `LatestNews-signing` folder now**, in two places (for example a USB stick and a cloud drive). If the key is lost, the app can't be updated. It would have to be uninstalled, which loses the reader's topics and wake-up time, and set up again. The script refuses to run a second time, so it can't replace the key by accident.

## 2. Build the app

```powershell
.\gradlew.bat assembleRelease
```

The app is `app\build\outputs\apk\release\app-release.apk` (about 2 MB).

If `keystore.properties` is missing (say on a new PC), the build makes `app-release-unsigned.apk` instead, which a phone won't install. Copy `keystore.properties` from the backup into the project folder and build again.

## 3. Put it on the phone

### If a test version is already on the phone

The test versions installed while the app was being built are signed with a different key, so the phone refuses to install this version over them ("App not installed" or `INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Uninstall the test version first: touch and hold the Latest News icon, tap **Uninstall**, then tap **OK**. The topics and wake-up time go back to the starting ones, and the widget has to be added again. This happens only once.

### Way A: over a USB cable (recommended)

This keeps working after Google's 2027 changes (see below).

1. On the phone, turn on USB debugging (once):
   1. Open **Settings → About phone → Software information** and tap **Build number** 7 times. It says "Developer mode has been turned on".
   2. Go back to **Settings**. Near the bottom, open **Developer options** and turn on **USB debugging**.
2. On the PC, install Samsung's **Android USB Driver for Windows** (once) from https://developer.samsung.com/android-usb-driver. Without it Windows often can't talk to a Samsung phone over USB.
3. Connect the phone to the PC with a USB cable that carries data. Many USB-C cables only charge; the one that came with the phone is a safe choice. Plug it straight into the PC, not into a hub.
4. With the phone unlocked, swipe down from the top of the screen, tap the USB notification ("Charging this phone via USB") and choose **Transferring files**.
5. Check that the PC can see the phone:

   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices -l
   ```

   - **Your phone is listed with `device`:** go on to the next step.
   - **It says `unauthorized`:** on the phone, tap **Allow** where it asks "Allow USB debugging?" (tick "Always allow from this computer"), then run the check again.
   - **Nothing is listed:** check steps 2 to 4. If that doesn't help, on the phone open **Settings → Developer options → Revoke USB debugging authorisations**, unplug the cable, plug it back in and run the check again.
   - **A line starting `emulator-` is listed:** that's an Android test phone running on the PC, not your phone. Close it (or close Android Studio) first, or the app is installed there instead.
6. On the PC:

   ```powershell
   & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\release\app-release.apk
   ```

   It should say `Success`.

If the phone won't connect or the install is blocked, Samsung's **Auto Blocker** may be on. It blocks USB commands and apps from outside the Galaxy Store and Play Store. Turn it off in **Settings → Security and privacy → Auto Blocker**, install, then turn it back on. Installed apps keep working with it on.

### Way B: copy the file to the phone

1. Copy `app-release.apk` to the phone: over the USB cable into the **Download** folder, or by Google Drive or email.
2. On the phone, open **My Files → Downloads** (or the Drive or email app) and tap `app-release.apk`.
3. The first time, the phone says it isn't allowed to install apps from this source. Tap **Settings**, turn on **Allow from this source**, then go back and tap **Install**.
4. If Google Play Protect says it doesn't recognise the app, tap **More details → Install anyway**. (Auto Blocker, above, also blocks this route while it's on.)

### Google's developer verification (from 2027)

Google is starting to require that apps installed outside the Play Store come from a verified developer. It began in a few countries on 30 September 2026 and Google says it will extend worldwide in 2027. What that means for this app:

- **Installing over USB (Way A) is not affected.** Google has said installs with `adb` keep working for unregistered apps.
- Installing from a file (Way B) on a certified phone will need either:
  - Google's "advanced flow" for unregistered apps, a one-off setting on the phone with warnings and a waiting period; or
  - registering the app under a free **limited distribution** (student and hobbyist) developer account. That account needs no fee or ID check and lets the app be installed on a small number of named phones.

Check https://developer.android.com/developer-verification for the current rules before an update in 2027.

## 4. Samsung settings that keep the news arriving

Samsung phones are strict about apps working in the background. Without these settings the morning fetch can be skipped and the widget goes stale. Do all three once, after installing. Menu names differ a little between One UI versions; if one isn't where described, search Settings for the word in bold.

1. **Battery: Unrestricted.** **Settings → Apps → Latest News → Battery**, choose **Unrestricted**.
2. **Keep it off the sleeping-apps lists.**
   1. Open **Settings → Battery → Background usage limits**. On older phones it's under **Settings → Battery and device care → Battery → Background usage limits**.
   2. Open **Sleeping apps** and **Deep sleeping apps**. If Latest News is in either list, select it and remove it.
   3. You don't need to add it to **Never auto sleeping apps** (or **Never sleeping apps**). Because the battery is set to Unrestricted, it isn't offered under **+** there, and that's fine: Unrestricted already lets it run in the background.
3. **Don't pause it when unused.** **Settings → Apps → Latest News**, turn off **Pause app activity if unused** (or **Remove permissions if app is unused**).

Now and then, check the battery setting is still **Unrestricted**. Some Samsung phones switch it back to Optimised on their own.

Also check **Settings → Apps → Latest News → Mobile data → Allow background data usage** is on, so it can fetch on mobile data when Wi-Fi is off.

Then open Latest News once. That sets up the regular background fetch and the morning alarm. In **Settings** inside the app, check the topics and set the wake-up time. The news is fetched about 75 minutes before that time.

## 5. Add the widget to the home screen

1. Touch and hold an empty part of the home screen, then tap **Widgets**.
2. Search for or scroll to **Latest News** and tap it.
3. Tap **Add**, or drag it onto the home screen. It opens at 4×4, showing 4 stories and 2 videos: rows 3 and 6 are the best videos from two different channels. Before any videos have been fetched (or with no channels) it shows 5 stories.
4. To change its size, touch and hold the widget and drag the edges of its frame. At 4×2 it shows the best story and the best video, without the website or channel names.

Tapping a story opens it in the browser. Tapping a video opens it in the YouTube app. **See all** opens the app.

## 6. YouTube channels

The app shows the newest videos from a list of YouTube channels: in a Videos panel at the top of the app, and as 1 or 2 rows on the widget. It starts with the 14 channels the reader watches. To change them, open the app, scroll to the bottom and tap **Settings**, then go to **Video channels**.

- **Add a channel:** on the phone, open the channel in the YouTube app, tap **Share**, then **Copy link**. In Latest News, tap **+ Add a channel**, paste the link into **Channel link** and tap **Add**. The app checks the link with YouTube, adds the channel by its name and fetches its videos.
- **Remove a channel:** tap **Remove** next to it, then **Remove** again. Its videos stop showing straight away.

Up to 20 channels. YouTube Shorts are never shown.

The videos come from YouTube's public channel feeds, so no Google account or sign-in is needed. YouTube sometimes turns these requests away for a moment. A channel that can't be fetched keeps its saved videos until the next try.

## 7. Installing an update later

1. In `app\build.gradle.kts`, add 1 to `versionCode` and change `versionName` (for example `versionCode = 3`, `versionName = "1.2"`).
2. Build again: `.\gradlew.bat assembleRelease`.
3. Install it the same way as before: Way A with the same `adb install -r` command, or Way B by tapping the new file. The phone shows **Update** instead of Install.
4. Open Latest News and tap **Refresh** once. The app only fetches by itself when its stories are over an hour old, so without this, new things in the update (like the videos in 1.2) can take up to a few hours to appear.

**Don't uninstall first.** An update installed over the app keeps the reader's topics, wake-up time, saved stories and widget. The battery settings from step 4 stay too. An update only installs if it's signed with the same key from step 1. That's why the key folder must be kept safe.
