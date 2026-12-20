"""Record a return to Home and count frames showing the magenta QA wallpaper."""

import os
import re
import subprocess as sp
import sys
import time
from pathlib import Path

import numpy as np

if not __debug__:
    raise RuntimeError("Test guards require normal Python mode")
os.chdir(Path(__file__).resolve().parents[1])
device = os.environ["ANDROID_SERIAL"]
assert re.fullmatch("emulator-[0-9]+", device)


def adb(*args):
    return sp.check_output(["adb", "-s", device, *args], text=True, timeout=35).strip()


def sh(*args):
    return adb("shell", *args)


assert (
    adb("emu", "avd", "name").splitlines()[0] == "Rill13"
    and sh("getprop", "ro.kernel.qemu") == "1"
)
label = sys.argv[1]
kind = sys.argv[2]
assert label in ("baseline", "black") and kind in (
    "gesture",
    "key",
    "back",
    "homebutton",
    "backbutton",
)
path = Path("build/qa") / label
path.mkdir(parents=True, exist_ok=True)
clip = path / (kind + ".mp4")
remote = "/sdcard/rill13-motion.mp4"
sh("input", "keyevent", "HOME")
time.sleep(0.8)
assert "Status: ok" in sh("am", "start", "-W", "-n", "dev.ink.fixture/.Sample")
time.sleep(0.9)
assert "dev.ink.fixture" in next(
    l for l in sh("dumpsys", "window").splitlines() if "mCurrentFocus=" in l
)
proc = sp.Popen(
    [
        "adb",
        "-s",
        device,
        "shell",
        "screenrecord",
        "--size",
        "464x1000",
        "--bit-rate",
        "5000000",
        "--time-limit",
        "5",
        remote,
    ]
)
time.sleep(0.9)
if kind == "gesture":
    sh("input", "swipe", "460", "1999", "464", "683", "280")
elif kind in ("homebutton", "backbutton"):
    assert sh("settings", "get", "secure", "navigation_mode") == "0"
    sh("input", "tap", "462" if kind == "homebutton" else "240", "1940")
else:
    sh("input", "keyevent", "HOME" if kind == "key" else "BACK")
assert proc.wait(timeout=14) == 0
adb("pull", remote, str(clip))
sh("rm", remote)
focus = next(l for l in sh("dumpsys", "window").splitlines() if "mCurrentFocus=" in l)
assert "dev.ink.home" in focus, focus
rgb = sp.check_output(
    [
        "ffmpeg",
        "-v",
        "error",
        "-i",
        str(clip),
        "-vf",
        "scale=232:500,setpts=N/FRAME_RATE/TB",
        "-fps_mode",
        "passthrough",
        "-pix_fmt",
        "rgb24",
        "-f",
        "rawvideo",
        "-",
    ]
)
img = np.frombuffer(rgb, np.uint8).reshape(-1, 500, 232, 3)
r, g, b = img.astype(np.int16).transpose(3, 0, 1, 2)
samples = ((r - g > 45) & (b - g > 45)).mean(axis=(1, 2))
n = sum(samples > 0.005)
print(
    f"{label} {kind}: {n}/{len(img)} frames show test wallpaper (>0.5% magenta); peak {100 * max(samples):.2f}%; returned to Rill."
)
assert len(img) >= 2
if label == "black":
    assert n == 0
