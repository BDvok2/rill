<h1 align="center">Rill</h1>

<p align="center">
  A black-and-white Android launcher. Your favorite apps are just names.
</p>

<p align="center">
  <a href="#install">Install</a> ·
  <a href="#gestures">Gestures</a> ·
  <a href="#workspaces">Workspaces</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#build">Build</a>
</p>

![Rill's app tray, nine-number workspace bar and two apps in split screen](docs/rill.png)

<p align="center">
  <a href="docs/screenshots/apps.png">App tray</a>　·　
  <a href="docs/screenshots/home.png">Home</a>　·　
  <a href="docs/screenshots/split.png">Split screen</a><br>
  <sub>Rill 1.4 · Android 8.0+ · <a href="LICENSE">MIT</a></sub>
</p>

Home shows the time, date, pinned apps and search. Swipe up for every app,
or sideways for another workspace. Unpin everything if you prefer an empty Home.
Android keeps its own notification shade and Quick Settings.

## Install

1. Download a signed APK from **Releases**, or [build from source](#build) to try changes before release.
2. Open the APK on your phone. After installation, open **Rill**.
3. Hold the clock, tap **Default launcher** and choose **Rill**.

To switch back, open **Settings → Apps → Default apps → Home app** and
select your previous launcher. You can then uninstall Rill like any other app.

## Gestures

| To… | Do this |
| :--- | :--- |
| Browse apps | Swipe up from the search bar, or tap the grid to keep the keyboard closed. |
| Pin an app | Hold its name in the tray and choose **Pin to Home**. |
| Reorder or remove a pin | Hold its name on Home and choose **Move earlier**, **Move later** or **Unpin from Home**. |
| Search apps and the web | Tap the search bar. Press Search to open the first match, or tap **Search the web**. With no matches, Search goes to the web. |
| Close the tray | Pull down on the handle or press Back. |
| Switch workspaces | Tap the number at the top and select **1–9**, or swipe sideways on Home. |
| Open alarms or settings | Tap the clock for alarms. Hold it for Rill settings. |

<p align="center">
  <a href="docs/screenshots/search.png"><img width="30%" src="docs/screenshots/search.png" alt="Local results for c, with Search the web above them"></a>
  <a href="docs/screenshots/pins.png"><img width="30%" src="docs/screenshots/pins.png" alt="Long-press menu for reordering or unpinning Messages"></a>
  <a href="docs/screenshots/settings.png"><img width="30%" src="docs/screenshots/settings.png" alt="Rill settings for Home, the workspace handle and wallpaper"></a>
  <br><sub>Search · Organize pins · Customize Home</sub>
</p>

## Workspaces

Tap the top-center number to expand the island. The white circle marks your
current workspace. Occupied numbers are bright; empty ones are gray.
Tap a number to switch or tap outside to dismiss.

**Use the island inside apps:** Hold the clock on Home, choose **Workspace
handle → Enable handle**, and allow **Display over other apps** for Rill.
The handle sits below the status bar. Turn it off from the same menu.
Android may hide it on protected screens.

**Keep a split pair:** Open the first app from Rill. Go Home, hold the second
app’s name and choose **Split with …**. Switch away, then select that number
to bring the pair back. Hold either name to unpair. This requires Android 12L
or newer and two compatible apps in your personal profile.

Rill saves the apps opened from its tray and pins for each number. Switching
returns to the saved pair, or the last app if there’s no pair. Hold a name to
remove it from the current workspace without uninstalling it. Empty spaces
open Home. Pins are shared across all nine spaces.

Android owns the running tasks. Rill can reopen apps but cannot guarantee
unsaved state, separate copies of the same app, or the divider position.
Splits created in Android Recents aren’t automatically recorded.

<details>
<summary>Why does my previous wallpaper flash when I go Home?</summary>

Android can show the system wallpaper behind the returning app. Hold the
clock and choose **Black Home wallpaper → Set black Home wallpaper** to make
that surface black too. This replaces your system Home wallpaper, even outside
Rill. Keep a copy of your old image if you want to restore it later.

</details>

## Privacy

Rill filters apps on your phone. Pins, workspace app IDs, split pairs and
preferences stay on the device. Rill keeps no search history. A submitted
web query goes to Android’s search provider or to Google in your browser.

The [manifest](AndroidManifest.xml) declares wallpaper access and an optional
overlay with a foreground service for the workspace handle. Rill has no
internet, notification-listener, accessibility or usage-history access.
It does not inspect other apps’ screens.

## Build

On Linux, install JDK 17, the Android SDK command-line tools, OpenSSL and
Python 3. From the repository root, with `ANDROID_HOME` set to your SDK:

```bash
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "platforms;android-35" "build-tools;35.0.0"
./build.sh
./tests/lint.sh
```

The script signs and verifies `build/Rill-local.apk`. It needs neither Gradle
nor a release key. A local build cannot update an installed release because
its signing key is different. Use an emulator for development.

See [Contributing](CONTRIBUTING.md) for device tests, code layout and release
builds. Rill is available under the [MIT license](LICENSE).

---

<sub>Screenshots: Android 14 emulator at <a href="https://support.google.com/pixelphone/answer/7158570?hl=en">Pixel 9 resolution</a> (1080 × 2424). The demo track comes from the <a href="tests/player">test player</a>. The phone frames and line art are part of this README, not the wallpaper.</sub>
