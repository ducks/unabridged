"""After smoke.py, with fixture.py --drop running, exercise a UIDT job."""
import hashlib
import subprocess
import time
from smoke import adb, pkg, shell, tap, ui


def copies():
    output = shell("run-as", pkg, "find", "no_backup", "-name", "0")
    return set(output.splitlines())


before = copies()

adb("reverse", "tcp:8787", "tcp:8787")
if any(text == "Collapse player" for text, _ in ui()):
    tap("Collapse player")
tap("Library")
tap("Add book")
if not any(text == "Download test audio" for text, _ in ui()):
    shell("input", "swipe", "540", "1150", "540", "400", "350")
tap("Download test audio")
if any(text.upper() == "ALLOW" for text, _ in ui()):
    shell("input", "keyevent", "4")
print(ui(), flush=True)
shell("input", "keyevent", "KEYCODE_SLEEP")
time.sleep(26)
shell("input", "keyevent", "KEYCODE_WAKEUP")
shell("wm", "dismiss-keyguard")
print(ui())

new = copies() - before
assert len(new) == 1, new
audio = subprocess.check_output(["adb", "exec-out", "run-as", pkg, "cat", new.pop()])
assert hashlib.sha256(audio).hexdigest() == "ef1da43c8e57a4320aefc493f22d2d14080c196d713fefe074ed292d6303a92a"
tap("MORNING WALK")
tap("Play")
time.sleep(3)
assert any(text == "Pause" for text, _ in ui())
tap("Pause")
