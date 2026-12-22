#!/usr/bin/env bash
# Verify any build of the current manifest, including a fresh contributor build.
set -euo pipefail
cd "$(dirname "$0")/.."
source scripts/android.sh
apk="${1:-build/Rill-local.apk}"
apksigner verify "$apk"
zipalign -c -p 4 "$apk"
python3 - "$apk" <<'PY'
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile

if not __debug__:
    raise RuntimeError("Verification requires Python assertions")
apk = sys.argv[1]
root = ET.parse("AndroidManifest.xml").getroot()
android = "{http://schemas.android.com/apk/res/android}"


def dump(command):
    return subprocess.check_output(["aapt", "dump", command, apk], text=True)


info = dump("badging")
assert "package: name='dev.ink.home'" in info
for attr in ("versionName", "versionCode"):
    assert f"{attr}='{root.attrib[android + attr]}'" in info, attr
assert "sdkVersion:'26'" in info and "targetSdkVersion:'35'" in info
manifest = subprocess.check_output(
    ["aapt", "dump", "xmltree", apk, "AndroidManifest.xml"], text=True
)
for category in ("HOME", "LAUNCHER"):
    assert "android.intent.category." + category in manifest
assert "NotificationListenerService" not in manifest
permissions = set(re.findall(r"uses-permission[^:]*: name='([^']+)'", dump("permissions")))
assert permissions == {"android.permission.SET_WALLPAPER"}, permissions
assert "E: service" not in manifest
assert manifest.count("E: activity (") == 1
assert "android.appwidget" not in manifest

with zipfile.ZipFile(apk) as archive:
    assert archive.testzip() is None
    dex = archive.read("classes.dex")
    assert not any(n.startswith(("lib/", "classes2")) for n in archive.namelist())
for marker in (
    b"pinned_components_v1",
    b"android.intent.action.WEB_SEARCH", b"Search apps & web", b"Pin to Home",
    b"Ldev/ink/home/Motion;", b"Black Home wallpaper",
):
    assert marker in dex, marker
for marker in (
    b"Ldev/ink/home/Workspace", b"Ldev/ink/home/SplitLaunch;", b"workspace_apps_",
    b"Split with ", b"AppWidgetManager;", b"AppWidgetHost;", b"CalendarContract",
    b"NotificationListenerService", b"CameraManager",
    b"dev.ink.fixture", b"dev.ink.second", b"getApplicationIcon", b"getBadgedIcon",
):
    assert marker not in dex, marker
print("PASS: signature, alignment, launcher, permissions and package contents.")
PY
