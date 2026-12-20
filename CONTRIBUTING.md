# Working on Rill

Keep app names readable without icons, preserve both swipe directions, and
test a short drag across a launch target. Please explain new permissions
before adding them. For a UI change, include before/after screenshots with
sample data rather than personal notifications or account names.

## Source map

The launcher lives in [src/dev/ink/home](src/dev/ink/home). There are no
bundled libraries or Gradle plugins.

| Files | Responsibility |
| --- | --- |
| `Home`, `WorkspaceBar`, `Motion` | Android lifecycle, two workspaces and gesture ownership |
| `Drawer` | App index, pins, local matching and web handoff |
| `Desk`, `Widgets` | Settings, widget picker, binding and persistent widget host |
| `Player`, `Sources`, `Cover` | Playback detection, player connections and artwork |
| `Ui`, [res](res) | Shared views, typography, drawables and themes |

## Local checks

Follow the [build instructions](README.md#build). Use JDK 17 on your PATH or
set `JAVA_HOME`. The build targets API 35 and compiles Java 8 source. Run from
the repository root:

```bash
./build.sh
./tests/verify.sh
./tests/lint.sh
./tests/build-players.sh
```

The build already runs the APK checks. Run `./tests/verify.sh path/to/file.apk`
to check another build of the same version. The check covers signature
validity, alignment, package identity, permissions, launcher intent filters and
test fixture exclusion. It does **not** authenticate a publisher.

The local key is generated in `build/local-signing/`. Deleting this directory
changes your local signing identity on the next build. Never commit any key
or publish a local APK as a release.

## Optional Android UI tests

Use a **disposable** Android 14 Google APIs x86_64 emulator named `Rill13`
with English (US), gesture navigation, default font scale, 924 × 2000 at
400 dpi. The tests change the default Home app, airplane mode, navigation,
display settings and wallpaper, and replace test installs. They reject
physical devices. The test player APKs are separate from Rill.

Install Android platform-tools, Pillow, NumPy and FFmpeg, then start the
emulator and wait for it to finish booting. Set `ANDROID_SERIAL` to its
serial from `adb devices`. After the local checks, run:

```bash
export PATH="$ANDROID_HOME/platform-tools:$PATH"
python3 tests/check.py standard
```

`standard` installs the two players and a fresh launcher, then tests Home,
the tray, the native shade and gesture cancellation. The optional scenarios
below reuse that installation. Run the empty-Home case last:

```bash
for scenario in pins web layouts playback widgets wallpaper navbuttons empty; do
  python3 tests/check.py "$scenario" || break
done
```

Screenshots, UI trees and recordings stay under `build/qa/`. The web test
expects the Google search provider. The frame tests use the magenta wallpaper
from the test fixture to detect flicker.

## Releases

1. Update `versionName` and increment `versionCode` in
   [AndroidManifest.xml](AndroidManifest.xml). Update the README and screenshots.
2. Run local checks and test an upgrade from the previous release on an emulator.
3. For production, point `RILL_KEYS` at a directory **outside the checkout**
   containing the existing PKCS#12 file `rill.p12` (alias `rill`) and its
   `password` file. Run `./build.sh release`. It fails if the key is missing.
4. Compare the signing certificate with a trusted previous release using
   `apksigner verify --print-certs`. Generate a checksum with
   `sha256sum Rill-<version>.apk > SHA256SUMS` from the build directory,
   substituting the actual version. Tag the tested commit and attach just
   the signed APK and checksum to the GitHub release.

GitHub Actions runs local checks. It has no release credentials and does not publish.
