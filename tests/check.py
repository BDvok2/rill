#!/usr/bin/env python3
"""Exercise actual Android UI, services, media sessions and player widgets.
Only the isolated Rill13 AVD is accepted. No commands are run on a phone.
Run with JAVA_HOME, adb, apksigner, zipalign and aapt from Android build tools on PATH.
"""

import hashlib
import os
import re
import subprocess as sp
import sys
import time
from io import BytesIO
from pathlib import Path
from xml.etree import ElementTree as ET

from PIL import Image

if not __debug__:
    raise RuntimeError("Test guards require normal Python mode")
os.chdir(Path(__file__).resolve().parents[1])
target = os.environ["ANDROID_SERIAL"]
assert re.fullmatch("emulator-[0-9]+", target)


def run(*args, binary=False):
    p = sp.run([str(x) for x in args], capture_output=True, timeout=45)
    if p.returncode:
        raise RuntimeError(
            (
                args,
                p.returncode,
                p.stderr.decode(),
                p.stdout.decode(errors="ignore")[:250],
            )
        )
    return p.stdout if binary else p.stdout.decode().strip()


def adb(*args, binary=False):
    return run("adb", "-s", target, *args, binary=binary)


def sh(*args):
    return adb("shell", *args)


assert adb("emu", "avd", "name").splitlines()[0] == "Rill13"
assert (
    sh("getprop", "ro.kernel.qemu") == "1"
    and sh("getprop", "sys.boot_completed") == "1"
)
assert "924x2000" in sh("wm", "size") and "400" in sh("wm", "density")
assert sys.flags.optimize == 0
test = sys.argv[1]
home = "dev.ink.home"
studio = "dev.ink.fixture"
radio = "dev.ink.second"
result = Path("build/qa") / test
result.mkdir(exist_ok=True, parents=True)
ui = []


def key(name):
    sh("input", "keyevent", name)


def tap(x, y):
    sh("input", "tap", x, y)


def read():
    global ui
    for attempt in range(3):
        if attempt:
            time.sleep(0.65)
        sh("rm", "-f", "/sdcard/rill13-tree.xml")
        if "dumped" not in sh("uiautomator", "dump", "/sdcard/rill13-tree.xml"):
            continue
        xml = adb("exec-out", "cat", "/sdcard/rill13-tree.xml", binary=True)
        (result / "last.xml").write_bytes(xml)
        ui = [n.attrib for n in ET.fromstring(xml).iter("node")]
        if ui:
            return
    raise AssertionError("Android view hierarchy unavailable")


def labels():
    return [s for n in ui for s in (n["text"], n["content-desc"]) if s]


def match(text):
    hits = [n for n in ui if text in (n["text"], n["content-desc"])]
    assert hits, (text, labels())
    return hits[-1]


def bounds(n):
    return tuple(map(int, re.findall(r"\d+", n["bounds"])))


def has(*keys):
    for k in keys:
        match(k)


def lacks(*keys):
    for k in keys:
        assert k not in labels(), (k, labels())


def click(label):
    l, t, r, b = bounds(match(label))
    tap((l + r) // 2, (t + b) // 2)


def check_idle():
    lacks(
        "Pause",
        "Next",
        "Previous",
        "Media",
        "MEDIA",
        "Now playing",
        "Playing",
        "Play",
        "Night Drive",
        "Live Session",
        "Blue Hour",
        "Daybreak",
        "Shoreline",
    )
    assert not any(
        x.startswith(("Open Studio", "Open Radio", "Widget ·")) for x in labels()
    ), labels()


def snap(name):
    data = adb("exec-out", "screencap", "-p", binary=True)
    (result / (name + ".png")).write_bytes(data)
    im = Image.open(BytesIO(data))
    im.load()
    return im


def art(img):
    row = next(
        n
        for n in reversed(ui)
        if n["content-desc"].startswith(("Open Studio", "Open Radio"))
    )
    _, top, right, bottom = bounds(row)
    thumb = next(
        n
        for n in ui
        if n["class"] == "android.widget.ImageView"
        and bounds(n)[1] >= top
        and bounds(n)[3] <= bottom
        and bounds(n)[0] < right * 0.25
    )
    l, t, r, b = bounds(thumb)
    assert r - l == b - t and r - l > 80
    rgb = [
        img.getpixel((x, y))[:3]
        for x in range(l + 4, r - 4, 3)
        for y in range(t + 4, b - 4, 3)
    ]
    assert all(max(v) == min(v) for v in rgb), "Non-monochrome artwork"
    assert len(set(rgb)) > 10, "Image is flat"
    return (l + r) // 2, (t + b) // 2, tuple(v[0] for v in rgb)


def install(apk):
    out = adb("install", "--no-incremental", "-r", apk)
    assert "Success" in out, out


def start_player(pkg=studio, mode="album", index=0, paused=False):
    res = sh(
        "am",
        "start",
        "-W",
        "-f",
        "0x14000000",
        "-a",
        "dev.ink.qa.T" + str(time.monotonic_ns()),
        "-n",
        pkg + "/.Sample",
        "--es",
        "mode",
        mode,
        "--ei",
        "track",
        index,
        "--ez",
        "paused",
        str(paused).lower(),
    )
    assert "Status: ok" in res, res
    key("HOME")
    time.sleep(0.55)
    read()


def top():
    return next(
        line
        for line in sh("dumpsys", "activity", "activities").splitlines()
        if "topResumedActivity=" in line
    )


def launch():
    assert "Success" in sh("cmd", "package", "set-home-activity", home + "/.Home")
    time.sleep(0.55)  # allow the previous install's Home task to be torn down
    key("HOME")
    time.sleep(1.2)
    read()
    if home + "/.Home" not in top():
        key("HOME")
        time.sleep(1.5)
        read()
    assert home + "/.Home" in top(), top()


def validate_apk(apk):
    run("tests/verify.sh", apk)
    data = Path(apk).read_bytes()
    base = sh("pm", "path", home).splitlines()[0].split(":", 1)[1]
    assert adb("exec-out", "cat", base, binary=True) == data
    print(
        "Signature, alignment and installed bytes: PASS",
        hashlib.sha256(data).hexdigest(),
    )


def setup(apk, reset=False):
    if reset and f"package:{home}" in sh("pm", "list", "packages", home).splitlines():
        sh("am", "force-stop", home)
        assert "Success" in adb("uninstall", home)
        time.sleep(0.85)
    for pkg in (studio, radio):
        sh("am", "force-stop", pkg)
    install(apk)
    launch()
    validate_apk(apk)


def prepare_players():
    for pkg in ("fixture", "second"):
        install("build/" + pkg + "/test.apk")


apk = Path("build/Rill-local.apk")
search = "Search apps & web"


def swipe(x, y, ex, ey, ms=250):
    sh("input", "swipe", x, y, ex, ey, ms)


def center(label):
    x, y, z, w = bounds(match(label))
    return (x + z) // 2, (y + w) // 2


def hold(label):
    x, y = center(label)
    swipe(x, y, x, y, 740)
    time.sleep(0.3)
    read()


def home_screen():
    key("HOME")
    time.sleep(0.6)
    read()
    has("1", "2", search, "All apps")
    lacks(
        "3",
        "Close app tray",
        "Now playing",
        "Calendar",
        "Connect calendar",
        "Controls",
        "Add widget",
    )
    check_idle()


def widget_screen():
    click("Widgets")
    time.sleep(0.95)
    read()
    has("Add widget", "Launcher settings")


def options():
    home_screen()
    header = next(t for t in labels() if re.fullmatch(r"\d\d:\d\d", t))
    hold(header)
    has("Rill", "Media sources", "Black Home wallpaper", "Pinned apps")


def wallpaper_id():
    m = re.search(
        r"System wallpaper state:\s*User 0: id=(\d+)", sh("dumpsys", "wallpaper")
    )
    assert m
    return int(m.group(1))


def neutral(image, padding=145):
    from PIL import ImageChops

    rgb = image.convert("RGB").crop((0, padding, image.width, image.height - 60))
    r, g, b = rgb.split()
    assert (
        ImageChops.difference(r, g).getextrema()[1] <= 1
        and ImageChops.difference(b, g).getextrema()[1] <= 1
    )


def text_rows(name, items, tray=False):
    # A row must consist of a label on the panel itself. Even the edges, top
    # and bottom of the 48+ dp touch rectangle must be exactly the background.
    im = snap(name).convert("RGB")
    neutral(im)
    bg = 18 if tray else 0
    rows = []
    for label in items:
        n = match(label)
        x, y, r, b = bounds(n)
        assert n["class"] == "android.widget.TextView" and not n["content-desc"], n
        assert b - y >= 118, (label, x, y, r, b)
        rows.append((x, y, r, b))
        if not tray:
            assert n["clickable"] == n["long-clickable"] == "true"
        if tray:
            x -= 18  # measure the gutter, not the leading glyph
        for crop in [
            (x, y, r, y + 5),
            (x, b - 5, r, b),
            (x, y, x + 3, b),
            (r - 3, y, r, b),
        ]:
            assert im.crop(crop).getextrema() == ((bg, bg),) * 3, (
                label,
                crop,
                im.crop(crop).getextrema(),
            )
    start = min(box[1] for box in rows)
    end = max(box[3] for box in rows)
    for n in ui:
        if n["class"] in (
            "android.widget.ImageView",
            "android.widget.Button",
            "android.widget.ImageButton",
        ):
            t = bounds(n)
            assert t[3] <= start or t[1] >= end, n
    return im


def mid_swipe(name, x, y, ex, ey):
    task = sp.Popen(
        [
            "adb",
            "-s",
            target,
            "shell",
            "input",
            "swipe",
            *map(str, [x, y, ex, ey, 2050]),
        ]
    )
    time.sleep(0.78)
    assert task.poll() is None, "Expected capture while finger was moving"
    im = snap(name)
    assert task.wait(timeout=7) == 0
    time.sleep(0.65)
    read()
    return im.convert("L")


def standard():
    prepare_players()
    before = wallpaper_id()
    setup(apk, True)
    assert before == wallpaper_id(), "Install must not automatically change wallpaper"
    has("1", "2", "Phone", "Messages", "Chrome", "Camera", search, "All apps")
    lacks("Calendar", "3", "Now playing", "Controls", "Media sources", "Flashlight")
    check_idle()
    text_rows("home", ["Phone", "Messages", "Chrome", "Camera"])
    print(
        "Fresh install, no Home media or custom controls, wallpaper left intact, four plain-text pins on pure black: PASS"
    )
    gestures()


def gestures():
    home_screen()
    # Same 24 dp drag that was a tap on the 1.2 release.
    swipe(250, 1800, 310, 1800, 165)
    time.sleep(0.45)
    read()
    has("Phone", search)
    lacks("Close app tray", "Add widget")
    snap("short")
    _, y = center("Phone")
    for dx, dy in (
        (60, 0),
        (-60, 3),
        (55, 49),
        (-56, -38),
        (2, 68),
        (-26, -60),
        (110, 10),
    ):
        swipe(440, y, 440 + dx, y + dy, 195)
        time.sleep(0.45)
        assert home + "/.Home" in top(), (dx, dy, top())
    read()
    has("Phone", search, "All apps")
    lacks("Add widget", "Close app tray", "App info")
    print(
        "Cancelled short, diagonal and vertical drags on search and pinned app; no false tap or menu: PASS"
    )
    # Cross a real launch target in both directions; verify live layers.
    im = mid_swipe("partial-page", 160, y, 830, y + 5)
    has("Add widget", "Launcher settings")
    lacks("Phone", search)
    assert (
        im.crop((0, 273, 310, 990)).getextrema()[1] > 150
        and im.crop((480, 330, 910, 960)).getextrema()[1] > 220
    )
    snap("widgets")
    swipe(815, 630, 145, 630, 360)
    time.sleep(0.55)
    read()
    has("Phone", search)
    swipe(740, center("Messages")[1], 100, center("Messages")[1], 310)
    time.sleep(0.5)
    read()
    has("Launcher settings")
    lacks("Phone")
    swipe(125, 670, 808, 676, 265)
    time.sleep(0.5)
    read()
    has("Phone")
    print(
        "Live side-by-side workspace translation, left and right swipes over real launch targets, no unintended app launch: PASS"
    )
    tray = mid_swipe("partial-tray", 460, 1800, 465, 300)
    has("Close app tray", "Clock", "Hold to pin")
    assert tray.getpixel((18, 1740)) == 18
    # The raised drawer appears beneath the still-visible clock, not over the whole screen.
    assert (
        tray.crop((100, 320, 825, 860)).getextrema()[1] > 35
        and tray.getpixel((50, 390)) == 0
    )
    txt = text_rows("apps", ["Camera", "Chrome", "Clock", "Contacts"], True)
    listnode = next(n for n in ui if n["class"] == "android.widget.ListView")
    assert listnode["scrollable"] == "true"
    assert not any(k.startswith(("Pin ", "Unpin ")) for k in labels())
    x, y = center("Clock")
    swipe(x - 100, y, x + 140, y + 3, 245)
    time.sleep(0.45)
    read()
    has("Clock", "Close app tray")
    lacks("App info")
    swipe(405, 1720, 405, 610, 405)
    time.sleep(0.7)
    read()
    has("Close app tray", "Studio")
    lacks("Camera")
    swipe(460, 190, 460, 1520, 410)
    time.sleep(0.6)
    read()
    has("Phone", search)
    lacks("Close app tray")
    swipe(400, 1790, 400, 1580, 480)
    time.sleep(0.5)
    read()
    has("Phone", search)
    lacks("Close app tray")
    print(
        "Tray follows touch; alphabetic text list, horizontal row cancellation, list scroll, pull-down and short-pull snap-back: PASS"
    )
    click("All apps")
    time.sleep(0.6)
    read()
    has("Clock")
    swipe(427, 985, 428, 1660, 355)
    time.sleep(0.6)
    read()
    has("Phone", search)
    try:
        swipe(252, 1, 252, 1820, 450)
        time.sleep(0.7)
        assert "NotificationShade" in next(
            line
            for line in sh("dumpsys", "window").splitlines()
            if "mCurrentFocus=" in line
        )
    finally:
        sh("cmd", "statusbar", "collapse")
        time.sleep(0.7)
    print(
        "Tray dismiss from first row and Android-native notification shade from top edge: PASS"
    )


def wallpaper():
    home_screen()
    validate_apk(apk)
    sh("am", "start", "-W", "-n", studio + "/.Backdrop")
    time.sleep(2)
    home_screen()
    assert "magenta home id=" in adb("logcat", "-s", "TestBackdrop", "-d")
    before = wallpaper_id()
    options()
    snap("settings")
    click("Black Home wallpaper")
    time.sleep(0.5)
    read()
    has("Cancel", "Set black Home wallpaper")
    snap("confirmation")
    click("Cancel")
    time.sleep(0.7)
    read()
    assert wallpaper_id() == before
    click("Black Home wallpaper")
    time.sleep(0.5)
    read()
    click("Set black Home wallpaper")
    time.sleep(3)
    after = wallpaper_id()
    assert after > before, (before, after)
    home_screen()
    neutral(snap("black"))
    print(
        f"Black wallpaper: cancel kept system Home id {before}; explicit confirm changed it to {after}; Rill returned on black."
    )


def query(term):
    home_screen()
    click(search)
    time.sleep(0.9)
    sh("input", "text", term.replace(" ", "%s"))
    time.sleep(0.4)
    read()
    has(term, "Clear search", "Search the web")
    assert any(
        n["class"] == "android.widget.EditText" and n["focused"] == "true" for n in ui
    ), labels()


def pins():
    validate_apk(apk)
    home_screen()
    if "Studio" in labels():
        hold("Studio")
        click("Unpin from Home")
        time.sleep(0.5)
        read()
    query("Studio")
    snap("local-and-web")
    assert (
        any(s.startswith("Matching apps") for s in labels())
        and labels().count("Studio") >= 3
    ), labels()
    hold("Studio")
    has("Pin to Home", "App info")
    snap("pin-menu")
    click("Pin to Home")
    time.sleep(0.6)
    home_screen()
    has("Studio", "Camera")
    assert center("Studio")[1] > center("Camera")[1]
    text_rows("pinned", ["Phone", "Camera", "Studio"])
    hold("Studio")
    has("Unpin from Home", "Move earlier", "App info")
    lacks("Move later")
    snap("reorder")
    click("Move earlier")
    time.sleep(0.6)
    read()
    assert center("Studio")[1] < center("Camera")[1]
    sh("am", "force-stop", home)
    launch()
    has("Studio")
    assert center("Studio")[1] < center("Camera")[1]
    print(
        "Search, long-press text to pin, move earlier, process restart and persisted order: PASS"
    )
    # Make sure an actual press launches, and that the same app is still a safe swipe origin.
    x, y = center("Studio")
    swipe(x, y, x + 78, y + 13, 235)
    time.sleep(0.5)
    read()
    has("Studio", "Phone", "All apps")
    click("Studio")
    time.sleep(0.95)
    assert studio + "/.Sample " in top(), top()
    home_screen()
    hold("Studio")
    click("Move later")
    time.sleep(0.6)
    read()
    assert center("Studio")[1] > center("Camera")[1]
    hold("Studio")
    click("Unpin from Home")
    time.sleep(0.5)
    read()
    lacks("Studio")
    has("Camera")
    print(
        "Press cancellation over new pin, real tap launch, move later and remove: PASS"
    )
    query("tud")
    has("Studio")
    click("Clear search")
    time.sleep(0.4)
    read()
    has("Clock", "Hold to pin")
    lacks("Search the web", "Clear search")
    sh("input", "text", "studIO")
    time.sleep(0.45)
    read()
    has("Studio")
    click("Studio")
    time.sleep(0.8)
    assert studio + "/.Sample " in top(), top()
    query("studio")
    key("ENTER")
    time.sleep(0.8)
    assert studio + "/.Sample " in top(), top()
    home_screen()
    lacks("Studio")
    print(
        "Substring and case-insensitive local search, clear, tap result, Enter on local match: PASS"
    )


def web():
    validate_apk(apk)
    assert sh("settings", "get", "global", "airplane_mode_on") == "1"
    for term, how in [("Studio", "explicit"), ("rill913 test", "enter")]:
        query(term)
        assert home + "/.Home" in top()
        snap("before-" + how)

        def launches():
            return {
                l
                for l in adb("logcat", "-d", "-s", "ActivityTaskManager:I").splitlines()
                if "START u0" in l and "act=android.intent.action.WEB_SEARCH" in l
            }

        before = launches()
        if how == "explicit":
            assert labels().count(term) >= 3
            click("Search the web")
        else:
            has("No matching apps")
            key("ENTER")
        time.sleep(1.5)
        assert launches() - before, top()
        assert "googlequicksearchbox" in top(), top()
        read()
        assert any(
            "googlequicksearchbox" in n["package"]
            and n["text"].casefold() == term.casefold()
            for n in ui
        ), labels()
        snap("sent-" + how)
        print(
            f"Offline {how} web handoff: ACTION_WEB_SEARCH opened Android's search app with exact query {term!r}: PASS"
        )
        key("HOME")
        time.sleep(0.5)
    home_screen()


def layouts():
    home_screen()
    validate_apk(apk)
    try:
        for size, scale, name in (
            ("800x1440", "1.0", "compact"),
            ("924x2000", "1.35", "large-type"),
            ("2000x924", "1.0", "landscape"),
            ("924x2000", "1.0", "portrait"),
        ):
            sh("wm", "size", size)
            sh("settings", "put", "system", "font_scale", scale)
            time.sleep(1.35)
            home_screen()
            im = snap(name)
            neutral(im)
            for label in ("Phone", "Messages", "Camera", search, "All apps"):
                l, t, r, b = bounds(match(label))
                assert 0 <= l < r <= im.width and 0 <= t < b <= im.height, (
                    label,
                    l,
                    t,
                    r,
                    b,
                )
            click("All apps")
            time.sleep(0.65)
            read()
            has("Close app tray", "Camera")
            snap(name + "-apps")
            key("BACK")
            time.sleep(0.6)
            read()
            has(search, "All apps")
            click(search)
            time.sleep(1)
            sh("input", "text", "Studio")
            time.sleep(0.5)
            read()
            snap(name + "-query")
            has("Search the web", "Studio")
            assert (
                labels().count("Studio") >= 2
                and match("Studio")["class"] == "android.widget.TextView"
            ), labels()
            x, y, r, b = bounds(match("Studio"))
            assert b - y >= 116, (name, b - y)
            if name == "landscape":
                click("Studio")
                time.sleep(0.9)
                assert studio + "/.Sample " in top(), top()
            print(
                name
                + ": clock, Home, plain app tray, local result and web action visible above keyboard: PASS"
            )
            key("HOME")
            time.sleep(0.5)
    finally:
        sh("wm", "size", "reset")
        sh("settings", "put", "system", "font_scale", "1.0")
    time.sleep(1)
    home_screen()


def empty():
    home_screen()
    validate_apk(apk)
    for label in ("Phone", "Messages", "Chrome", "Camera"):
        hold(label)
        click("Unpin from Home")
        time.sleep(0.5)
        read()
        lacks(label)
    sh("am", "force-stop", home)
    launch()
    lacks("Phone", "Messages", "Chrome", "Camera", "Pin apps")
    has(search, "All apps")
    snap("empty-home")
    query("Studio")
    hold("Studio")
    click("Pin to Home")
    time.sleep(0.5)
    home_screen()
    has("Studio")
    lacks("Phone", "Chrome")
    print(
        "An intentionally empty Home survives restart and accepts a new first pin: PASS"
    )


def playback():
    home_screen()
    validate_apk(apk)
    for package in (radio, studio):
        sh("am", "force-stop", package)
    start_player(paused=True)
    check_idle()
    widget_screen()
    check_idle()
    key("HOME")
    time.sleep(0.5)
    start_player()
    has(search, "Phone")
    check_idle()
    snap("playing-home")
    widget_screen()
    has("Night Drive", "Glass Harbor", "Pause", "Next", "Previous")
    first_im = snap("playing-widgets")
    neutral(first_im)
    fx, fy, first = art(first_im)
    click("Next")
    time.sleep(0.35)
    read()
    has("Daybreak", "North Window")
    lacks("Night Drive")
    _, _, second = art(snap("next"))
    assert first != second
    click("Previous")
    time.sleep(0.35)
    read()
    has("Night Drive", "Glass Harbor")
    tap(fx, fy)
    time.sleep(0.8)
    assert studio + "/.Sample$Track " in top(), top()
    read()
    has("Now playing · Night Drive")
    home_screen()
    widget_screen()
    click("Night Drive")
    time.sleep(0.85)
    assert studio + "/.Sample$Track " in top(), top()
    print(
        "Home remains clear while playing. Widgets: active-only title, grayscale artwork, next, previous, artwork and title links: PASS"
    )
    home_screen()
    widget_screen()
    click("Pause")
    time.sleep(0.85)
    read()
    has("Add widget")
    check_idle()
    assert "state=PAUSED(2)" in sh("dumpsys", "media_session")
    key("KEYCODE_MEDIA_PLAY")
    time.sleep(1)
    read()
    has("Night Drive")
    key("KEYCODE_MEDIA_PAUSE")
    time.sleep(0.85)
    read()
    check_idle()
    snap("paused")
    print(
        "Card disappears on pause, returns on external resume, disappears on pause again: PASS"
    )
    for mode in ("uri", "noart", "long", "display", "nopi"):
        key("HOME")
        time.sleep(0.4)
        start_player(mode=mode)
        check_idle()
        widget_screen()
        has("Pause", "Next", "Previous")
        frame = snap(mode)
        neutral(frame)
        if mode == "uri":
            has("Night Drive")
            _, _, uri = art(frame)
            assert sum(abs(i - j) for i, j in zip(uri, first)) / len(first) < 5
        elif mode == "display":
            has("Live Session", "Room 14")
            art(frame)
        elif mode == "long":
            has("Glass Harbor")
        elif mode == "noart":
            has("Night Drive", "Glass Harbor")
        elif mode == "nopi":
            click("Night Drive")
            time.sleep(0.85)
            assert studio + "/.Sample " in top(), top()
    sh("am", "force-stop", studio)
    home_screen()
    widget_screen()
    check_idle()
    print(
        "Local URI, no cover, long title, display artwork and open-source-app fallback without a session link: PASS"
    )


def choose_widget(name):
    for _ in range(10):
        if name in labels():
            hits = [n for n in ui if n["text"] == name]
            if len(hits) >= 2 or (hits and bounds(hits[0])[1] < 385):
                break
        swipe(430, 1580, 431, 825, 550)
        time.sleep(0.45)
        read()
    click(name)
    time.sleep(0.8)
    read()
    for label in ("Create", "CREATE", "Add", "ADD", "Allow", "ALLOW"):
        if label in labels():
            click(label)
            time.sleep(0.8)
            read()
            break


def widgets():
    home_screen()
    validate_apk(apk)
    for package in (studio, radio):
        sh("am", "force-stop", package)
    start_player(radio)
    check_idle()
    widget_screen()
    has("Now playing", "Pause")
    lacks("Blue Hour")
    click("Launcher settings")
    time.sleep(0.55)
    read()
    click("Media sources")
    time.sleep(0.5)
    read()
    lacks("Now playing card", "Home media")
    click("Choose a player widget")
    time.sleep(0.45)
    read()
    choose_widget("Radio")
    has("Widget · Blue Hour")
    neutral(snap("widget"))
    click("Widget · Blue Hour")
    time.sleep(0.95)
    assert radio + "/.Sample$Track " in top(), top()
    home_screen()
    widget_screen()
    has("Widget · Blue Hour")
    key("KEYCODE_MEDIA_PAUSE")
    time.sleep(0.9)
    read()
    check_idle()
    options()
    click("Media sources")
    time.sleep(0.45)
    read()
    click("Remove player widget")
    time.sleep(0.5)
    read()
    has("Choose a player widget")
    print(
        "Session-only player: fallback widget binding, artwork, title, source link, hide on pause, removal: PASS"
    )
    home_screen()
    widget_screen()
    click("Add widget")
    time.sleep(0.45)
    read()
    choose_widget("Radio")
    has("Widget · Blue Hour", "Edit widget")
    snap("ordinary")
    click("Edit widget")
    time.sleep(0.4)
    read()
    before = next(s for s in labels() if re.fullmatch(r"\d+ dp", s))
    click("Taller")
    time.sleep(0.25)
    read()
    expected = str(int(before.split()[0]) + 24) + " dp"
    has(expected)
    click("Save height")
    time.sleep(0.5)
    read()
    has("Widget · Blue Hour")
    sh("am", "force-stop", home)
    launch()
    widget_screen()
    has("Widget · Blue Hour")
    click("Edit widget")
    time.sleep(0.4)
    read()
    has(expected)
    click("Remove widget")
    time.sleep(0.5)
    read()
    has("Add a widget")
    lacks("Edit widget", "Widget · Blue Hour")
    home_screen()
    print("Ordinary widget: bind, resize, persist across restart, remove: PASS")


def navbuttons():
    home_screen()
    validate_apk(apk)
    assert sh("settings", "get", "secure", "navigation_mode") == "2"
    prefix = "com.android.internal.systemui.navbar."
    try:
        sh("cmd", "overlay", "enable-exclusive", "--category", prefix + "threebutton")
        time.sleep(2)
        assert sh("settings", "get", "secure", "navigation_mode") == "0"
        home_screen()
        has("Messages", "Phone")
        im = snap("home")
        assert bounds(match(search))[3] < im.height - 120
        swipe(350, 1750, 350, 550, 330)
        time.sleep(0.7)
        read()
        has("Clock", "Close app tray")
        snap("apps")
        tap(240, 1940)
        time.sleep(0.8)
        read()
        has("Phone", "All apps")
        for action in ("homebutton", "backbutton"):
            print(run(sys.executable, "tests/return.py", "black", action))
        # Verify the same short drag threshold in 3-button mode.
        home_screen()
        x, y = center("Phone")
        swipe(x, y, x + 53, y - 5, 180)
        time.sleep(0.55)
        read()
        has(search, "Phone")
        print(
            "Three-button navigation, safe bottom inset, tray, Back, Home and short-swipe cancellation: PASS"
        )
    finally:
        sh("cmd", "overlay", "enable-exclusive", "--category", prefix + "gestural")
        time.sleep(2)
        assert sh("settings", "get", "secure", "navigation_mode") == "2"


def main():
    sh("cmd", "connectivity", "airplane-mode", "enable")
    sh("input", "keyevent", "KEYCODE_WAKEUP")
    sh("wm", "dismiss-keyguard")
    if test in (
        "standard",
        "gestures",
        "wallpaper",
        "pins",
        "web",
        "layouts",
        "empty",
        "playback",
        "widgets",
        "navbuttons",
    ):
        globals()[test]()
    else:
        raise ValueError(test)
    assert "Process: dev.ink.home" not in adb("logcat", "-b", "crash", "-d")
    print(
        test.upper()
        + " PASS • Android "
        + sh("getprop", "ro.build.version.release")
        + " / API "
        + sh("getprop", "ro.build.version.sdk")
    )


if __name__ == "__main__":
    main()
