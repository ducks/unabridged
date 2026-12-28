"""After smoke.py, with fixture.py --drop running, exercise a UIDT job."""
import time
from smoke import adb, shell, tap, ui

adb("reverse", "tcp:8787", "tcp:8787")
tap("Add")
tap("Download test audio")
if any(text.upper() == "ALLOW" for text, _ in ui()):
    shell("input", "keyevent", "4")
print(ui(), flush=True)
shell("input", "keyevent", "KEYCODE_SLEEP")
time.sleep(26)
shell("input", "keyevent", "KEYCODE_WAKEUP")
shell("wm", "dismiss-keyguard")
print(ui())
