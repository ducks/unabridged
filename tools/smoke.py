"""Android 14 AOSP emulator smoke test. Use only with a disposable AVD."""
import os
import re
import subprocess
import time
import xml.etree.ElementTree as ET

assert os.environ["ANDROID_SERIAL"].startswith("emulator-")
pkg = "dev.getmoist.unabridged"


def adb(*args):
    return subprocess.check_output(["adb", *map(str, args)], text=True).strip()


def shell(*args):
    return adb("shell", *args)


def ui():
    time.sleep(.7)
    shell("uiautomator", "dump", "/sdcard/ua.xml")
    root = ET.fromstring(adb("exec-out", "cat", "/sdcard/ua.xml"))
    return [(i.get("text") or i.get("content-desc"), i.get("bounds")) for i in root.iter("node") if i.get("text") or i.get("content-desc")]


def tap(label):
    items = ui()
    bounds = next((b for t, b in items if t == label or (label == "Morning" and t.startswith(label))), None)
    assert bounds, items
    x, y, right, bottom = map(int, re.findall(r"\d+", bounds))
    shell("input", "tap", (x + right) // 2, (y + bottom) // 2)


def start():
    shell("am", "start", "-n", pkg + "/.MainActivity")


if __name__ == "__main__":
    adb("push", "app/src/test/resources/both.m4b", "/sdcard/Download/Morning.m4b")
    shell("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE",
          "-d", "file:///sdcard/Download/Morning.m4b")
    if any(t=="Select again" for t,_ in ui()):
        tap("Select again")
        tap("Choose files")
    elif not any(t in ("Recent","Import") for t, _ in ui()):
        start()
        time.sleep(2)
        if not any(t == "Choose files" for t, _ in ui()):
            tap("Add book")
        tap("Choose files")
    if not any(t=="Import" for t,_ in ui()):
        if not any(t.startswith("Morning") for t, _ in ui()):
            shell("input", "tap", 55, 93)
            tap("Downloads")
        tap("Morning")
    tap("Import")
    time.sleep(2)
    tap("MORNING WALK")
    print(ui(), flush=True)
    tap("Play")
    time.sleep(3)
    print(ui(), flush=True)
    shell("input", "keyevent", "KEYCODE_SLEEP")
    time.sleep(6)
    shell("input", "keyevent", "KEYCODE_WAKEUP")
    shell("wm", "dismiss-keyguard")
    tap("Pause")
    print(ui())
