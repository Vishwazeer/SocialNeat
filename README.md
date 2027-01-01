<p align="center">
  <img src="docs/play/feature-1024x500.png" width="820" alt="SocialNeat: open Instagram on purpose" />
</p>

<h1 align="center">SocialNeat</h1>

<p align="center">
  An Android app that asks why you're opening Instagram, hides everything you didn't come for, and holds you to a time limit.
</p>

<p align="center">
  <a href="https://github.com/Vishwazeer/SocialNeat/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/Vishwazeer/SocialNeat?style=flat-square&color=9CC4A9&labelColor=17171A"></a>
  <img alt="Android 8.0+" src="https://img.shields.io/badge/Android-8.0%2B-9CC4A9?style=flat-square&labelColor=17171A">
  <img alt="Kotlin + Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-9CC4A9?style=flat-square&labelColor=17171A">
</p>

---

You open Instagram to check one saved reel. Twenty minutes later you've watched every story, scrolled the feed and fallen into Reels. SocialNeat puts a pause between you and the app: when Instagram opens, you choose what you're there for, and only that stays visible.

<p align="center">
  <img src="docs/play/screenshot-1.png" width="260" alt="Choosing sections and a reason when Instagram opens" />
  <img src="docs/play/screenshot-2.png" width="260" alt="Home covered during a session, with the countdown at the top" />
  <img src="docs/play/screenshot-3.png" width="260" alt="The SocialNeat app with today's time and the daily limit" />
</p>

## Features

**Asks first.** When Instagram opens, you choose which sections to show, a reason (Saved posts, Reply to DMs, Watch stories, Post something, Look someone up, Just browsing) and for how long (2 to 30 minutes). Picking a reason switches on what it needs, and never changes sections you've already set yourself.

**Hides what you didn't come for.** Six sections can be switched off per session:

| Section | When it's off |
| --- | --- |
| Stories | The stories row is covered and the story viewer closes itself |
| Home feed | Posts and suggested reels on Home are covered |
| Reels | The Reels tab is locked: a tap does nothing |
| Messages | The Messages tab is locked and chats close themselves |
| Search | The Search tab is locked (unless the Explore grid is on) |
| Explore grid | The suggested grid under Search is covered; searching for people still works |

Profile, Saved and posting are always available.

**One reel at a time.** With Reels off, a reel opened from a DM, Explore, a profile or Saved plays on its own. Swiping to the next one does nothing, and if a swipe slips through, SocialNeat scrolls straight back to the reel you opened.

**A timer you can see.** A small pill at the top shows the time left and turns coral in the last 30 seconds. When time is up you can close Instagram or take one extra minute, once. After that, the only option is to close.

**A daily limit.** Set any limit from 1 minute to 3 hours with a slider. Once today's time is used up, Instagram shows "That's Instagram for today" every time it opens, until midnight.

**Picks up where you left off.** Leaving Instagram (going home, switching apps, locking the screen) pauses the timer. Come back within 30 seconds and you carry on with the same sections and the same time left. Stay away longer and the session ends, so the next open asks again.

**Updates itself.** New versions published here are downloaded and installed automatically whenever the phone is online. This can be turned off in the app.

**Private by design.** SocialNeat looks at Instagram's screen to know what to cover: which tab is selected, where the stories row is, and, to keep you on one reel, that reel's author and caption. None of it is saved or sent anywhere. There is no account, no analytics and no server; the only network requests check this repository for a new release and download it. See the [privacy policy](PRIVACY.md).

## Install

<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/Vishwazeer/SocialNeat"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" height="54" alt="Get it on Obtainium" /></a>

With [Obtainium](https://github.com/ImranR98/Obtainium), tap the button on your phone, or choose **Add App** and paste `https://github.com/Vishwazeer/SocialNeat`. Then start at step 2, and turn off **Install updates automatically** in SocialNeat so only one of them handles updates.

Without Obtainium:

1. Download **`SocialNeat-v*.apk`** from the [latest release](https://github.com/Vishwazeer/SocialNeat/releases/latest) on your phone and open it. Allow your browser or file manager to install apps if Android asks.
2. Open SocialNeat and tap **Open Accessibility settings**. Find **SocialNeat focus blocker** (on Xiaomi it's under *Downloaded apps*) and turn it on.
3. If that switch is greyed out ("Restricted setting"), open **App info** for SocialNeat, tap **⋮** at the top right, choose **Allow restricted settings**, then go back to step 2.
4. For automatic updates, tap **Allow installing updates** in the app's Updates section.
5. **Xiaomi, Redmi, POCO, Oppo, Vivo and similar:** in App info set **Battery saver → No restrictions** and turn on **Autostart**, so the system doesn't stop the blocker in the background.

Open Instagram. You'll be asked what you're there for.

> If you installed an earlier development build, uninstall it first: release builds are signed with a different key.

## How it works

SocialNeat is an [Accessibility Service](https://developer.android.com/guide/topics/ui/accessibility/service). When Instagram is in front, it looks up a handful of Instagram's view IDs directly (for example `reels_tray_container` is the stories row and `clips_tab` is the Reels tab). From those it works out which screen you're on and draws overlay panels that hide the sections you turned off.

- **Panels** are built once when a session starts and only moved or hidden after that, so covering a section takes a single frame.
- **Tab locks** are small transparent windows over the Reels, Messages and Search buttons that swallow the tap, so a locked page never opens.
- **The tab-bar skirt** covers the strip around Instagram's floating tab bar, where the feed would otherwise show through.
- **Instant covers.** When you tap a tab, the panel for that tab goes up immediately, based on where it was last time. The next screen check then adjusts it.
- **The purpose, time's-up and limit screens** are full-screen accessibility overlays drawn with Jetpack Compose. That lets them appear over Instagram even on phones that block apps from opening screens in the background.

If Instagram renames its view IDs in an update and blocking stops working, the names live in one file, [`IgScreen.kt`](app/src/main/java/app/socialneat/IgScreen.kt). The service logs what it detects on each screen:

```powershell
adb logcat -s SocialNeat
```

This logging is stripped from release builds.

## Project structure

```
app/src/main/java/app/socialneat/
├── FocusService.kt   Accessibility service: sessions, timer, daily limit, what to cover, tab locks, single-reel guard
├── IgScreen.kt       Reads Instagram's screen: selected tab, stories row, viewers, search bar, reel viewer
├── Overlays.kt       Cover panels, tab locks, tab-bar skirt, reel guard and the countdown pill (Views)
├── GateOverlay.kt    Hosts the Compose screens in an overlay window
├── GateUi.kt         Purpose, time's-up and daily-limit screens
├── MainActivity.kt   The app: status, today's usage, daily limit, updates, setup
├── Session.kt        Sections, purposes, the running session and the daily limit
├── Pause.kt          Pausing for banking apps, and the Quick Settings tile
├── Consent.kt        Accessibility explanation, used only by the Play version
└── Theme.kt          Colours, type (Outfit and Geist Mono) and the logo mark
```

The released app is the `github` version, which updates itself from the releases here. `app/src/play` and [`docs/play`](docs/play) hold a Google Play version that isn't published.

## Build from source

Requirements: Android Studio (or JDK 17 and the Android SDK with API 37).

```powershell
.\gradlew assembleGithubDebug
```

The debug APK is written to `app/build/outputs/apk/github/debug/`.

### Signed release

Create `keystore.properties` in the project root (it is git-ignored):

```properties
storeFile=C:/path/to/release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Then:

```powershell
.\gradlew assembleGithubRelease
```

The release APK is shrunk with R8 and signed with that key, at `app/build/outputs/apk/github/release/app-github-release.apk`. Every release must be signed with the same key, or phones can't update to it.

### Publishing an update

1. Raise `versionCode` and `versionName` in [`app/build.gradle.kts`](app/build.gradle.kts).
2. Build the signed release.
3. Create a GitHub release tagged `vX.Y.Z` and attach the APK.

Installed copies pick it up the next time they check, within a few hours while online, or straight away with **Check and update now**.

## Limitations

- **Android only.** iOS doesn't allow one app to look inside or change another.
- **Instagram updates can rename views.** Blocking for that part then stops until [`IgScreen.kt`](app/src/main/java/app/socialneat/IgScreen.kt) is updated.
- **Some banking apps refuse to run** while an accessibility app from outside the Play Store is on. Tap **Pause for banking** in SocialNeat, or its Quick Settings tile, to switch it fully off first. To let it switch itself back on after about 15 minutes, run this once from a computer: `adb shell pm grant app.socialneat android.permission.WRITE_SECURE_SETTINGS`
- **It can be switched off.** Turning off the accessibility service or uninstalling the app turns blocking off; Android doesn't let an app prevent that.
- **Some phones stop background services.** Check the battery and autostart settings above if blocking stops after a while.

## Credits

- Typefaces: [Outfit](https://github.com/Outfitio/Outfit-Fonts) and [Geist Mono](https://github.com/vercel/geist-font), both under the SIL Open Font License 1.1 (see [`licenses/`](licenses)).
- Built with Kotlin and Jetpack Compose.

SocialNeat is an independent project and is not affiliated with or endorsed by Instagram or Meta.
