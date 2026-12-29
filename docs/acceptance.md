# Milestone 1 checks

Run on 2026-12-28 with JDK 21, Gradle 8.13, SDK 36 and AOSP Android 14
(API 34, x86_64 emulator, 720 × 1440, KVM, no host audio). Results below are
development runs across successive debug builds. Playback means advancing
Media3 position and session state. Audible output and physical controls need
a phone. No account or real purchase was used.

| Check | Result | Evidence |
| --- | --- | --- |
| Local M4B | Passed | Files picker, 382,171 bytes private, Morning walk, 90 s, chapters Sunrise and The trail. An early hard-link publication failed. Switching to rename and tapping Retry recovered the existing entry. |
| MP3 ZIP | Passed | Final APK imported 81,338 bytes, displayed Track 2 before Track 10 and played into Track 10 at seven seconds. Multiple archives tested on JVM only. |
| HTTP drop | Passed | UIDT request for 17,159,387 bytes. Connection cut after 6,348,973 bytes (37% rounded down), 206 from that offset, one retry, Ready. |
| Process stop | Passed | Force-stopped the emulator app mid-transfer. Reopening showed Paused and 5,570,560 bytes. Manual Resume requested exactly that offset. Earlier books remained Ready. |
| In-app Pause | Passed | Paused the resumed job, force-stopped and reopened. It stayed paused. Explicit Resume reused 9,437,184 bytes and finished with zero additional automatic retries. The initial display lagged at 9,125,888. Added disk reconciliation and a JVM regression for the count. |
| Screen-off network loss | Passed | While downloading, slept the emulator, enabled airplane mode for seven seconds and restored connectivity. JobScheduler redelivered the job and the server observed a 206 from 4,005,888. Ready, zero engine retries. |
| Screen-off playback | Passed | Position advanced from 4 s to 14 s through six seconds asleep, then paused. |
| Reboot and offline seek | Passed | Rebooted emulator, enabled airplane mode after boot, opened a downloaded book, tapped Play and Skip 30s twice. Session PLAYING at 66,476 ms of 90,000, second chapter. Cold launch later showed the completed position without autoplay. |
| Android task manager Stop | Untested | Separate from adb force-stop and the in-app Pause control. |
| Physical GrapheneOS, audio routes, TalkBack, interruptions | Untested | No attached phone. |
| Native Libro.fm listing and downloads | Blocked | No verified permitted client access or account. Browser import is separate. |
| Live standalone HTTPS | Untested | No private link supplied. |
| Open with and Share | Untested | Intent filters present. |

All three completed HTTP copies matched the host SHA-256
`ef1da43c8e57a4320aefc493f22d2d14080c196d713fefe074ed292d6303a92a`.
This comparison is specific to the controlled fixture.

## Repeat

Run `make setup test lint build`. The JVM suite exercises the production stream
engine against MockWebServer including wrong offsets, validators, ignored
ranges, 416, expiration, HTML, unknown length, digest, truncation, space,
retry delays and a fresh Fetch instance after interruption. It also checks
the writer gate, stale generations, publication crash recovery, ZIP corruption,
unsafe paths, numeric sorting, chapter samples and book timeline boundaries.
Room, service and JobScheduler behavior require the emulator steps.

For the debug fixture run `python3 tools/fixture.py --drop` at the repo root.
In another terminal select your test emulator with ANDROID_SERIAL,
run `make install`, then `adb reverse tcp:8787 tcp:8787`. Choose **Add →
Download test audio**. The server prints offsets. Use `touch .offline` and
`rm .offline` to simulate an extended outage, or toggle the emulator's network.
Stop the server with Ctrl+C. The synthetic M4Bs are FFmpeg AAC sine tones,
with chapters at 0 and 30 s. both.m4b contains Nero and QuickTime chapters,
qt.m4b used the disable_chpl muxer flag. The server adds a 16 MiB MP4 free box.
No fixture audio or loopback URL is shipped in the release variant.

On a clean disposable AOSP emulator, the helper scripts
`python3 tools/smoke.py` and `python3 tools/download.py` automate picker,
sleep and download taps. They assume English and the above screen size.
Check the printed UI state. To test process interruption separately, use
`adb shell am force-stop dev.getmoist.unabridged` midway through another
download. Reopen, compare the saved bytes with the next server offset, pause,
restart and verify nothing transfers until Resume. Compare the completed
fixture against the server hash using the debug-only command below on a
synthetic test library.

```sh
adb shell run-as dev.getmoist.unabridged find no_backup -name 0 -exec sha256sum '{}' +
```

For remaining phone checks, repeat with a purchased book. Test notification
and headset controls with the screen locked, unplug headphones and interrupt
with a call. Test the Android active apps Stop action separately. Reboot offline,
seek near the end, change books and return. Confirm independent speed, position
and bookmarks, then remove the private copy and inspect the original in Files.
Record OS, stage, bytes and retries. Avoid sharing real URLs or library contents.

## Experimental Libro.fm sign-in

The login build passed 29 JVM tests, including five using a local MockWebServer
for password submission, session restoration, the first-page access check,
sign-out, refusal, redirect handling, malformed responses and expiry.
Run `make test`. On the API 34 emulator the instrumentation test passed with
a synthetic token. It checks encrypted storage, reopening, distinct IVs,
tamper detection and deletion. Run `./gradlew :app:connectedDebugAndroidTest`
on a disposable emulator. The tests send no credentials to Libro.fm.

Live check still untested. Under Add choose Sign in to Libro.fm and submit on
the device. If accepted, use Check library access, restart, and repeat the
check before signing out. Confirm local audio remains playable. Record only the
status or HTTP code. Do not share credentials or the session file.
