<h1 align="center">Rill</h1>

<p align="center">
  A black-and-white Android launcher. Your favorite apps are just names.
</p>

<p align="center">
  <a href="#install">Install</a> ·
  <a href="#gestures">Gestures</a> ·
  <a href="#widgets-and-music">Widgets</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#build">Build</a>
</p>

![Rill's alphabetized app tray, text-only Home screen, and Widgets workspace with music playing and an analog clock](docs/rill.png)

<p align="center">
  <a href="docs/screenshots/apps.png">App tray</a>　·　
  <a href="docs/screenshots/home.png">Home</a>　·　
  <a href="docs/screenshots/widgets.png">Widgets</a><br>
  <sub>Rill 1.3 Standard · Android 8.0+ · 74 KiB APK · <a href="LICENSE">MIT</a></sub>
</p>

Home shows the time, date, pinned apps and search. Swipe up for every app,
or sideways for widgets. Unpin everything if you prefer an empty Home.
Android keeps its own notification shade and Quick Settings.

## Install

1. Open **Releases** on this repository and download **Rill-1.3.apk** under **Assets**.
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
| Switch workspaces | Swipe sideways or tap **1** or **2**. |
| Open alarms or settings | Tap the clock for alarms. Hold it for Rill settings. |

<p align="center">
  <a href="docs/screenshots/search.png"><img width="30%" src="docs/screenshots/search.png" alt="Local results for c, with Search the web above them"></a>
  <a href="docs/screenshots/pins.png"><img width="30%" src="docs/screenshots/pins.png" alt="Long-press menu for reordering or unpinning Messages"></a>
  <a href="docs/screenshots/settings.png"><img width="30%" src="docs/screenshots/settings.png" alt="Rill settings for Home, wallpaper, widgets and media"></a>
  <br><sub>Search · Organize pins · Customize Home</sub>
</p>

## Widgets and music

Tap **2 → +** to add a widget. The settings button next to its name
lets you change the height or remove it.

The playback card appears **only on workspace 2, only while audio is playing**.
Tap the title or cover to open a compatible player. Some players share only
basic controls. If yours has a widget, try **Media sources → Choose a player
widget** in Rill settings.

<details>
<summary>Why does my previous wallpaper flash when I go Home?</summary>

Android can show the system wallpaper behind the returning app. Hold the
clock and choose **Black Home wallpaper → Set black Home wallpaper** to make
that surface black too. This replaces your system Home wallpaper, even outside
Rill. Keep a copy of your old image if you want to restore it later.

</details>

## Privacy

Rill filters apps on your phone and stores pins, widget IDs, sizes and
preferences locally. It keeps no search history. A submitted web query goes to
Android's search provider, or to Google in your browser if no provider is available.

The [manifest](AndroidManifest.xml) requests only widget binding and wallpaper
access. Rill needs no internet, calendar or notification access. Widgets and
search providers are separate apps with their own permissions.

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
