# Native Android review

| Destination | Earlier Android UI | Current Android UI |
| --- | --- | --- |
| Library | [Light](screenshots/library-light.png) · [Dark](screenshots/library-dark.png) | [Day](screenshots/m2/library-day.png) · [Night](screenshots/m2/library-night.png) |
| Player | [Light](screenshots/player-light.png) · [Dark](screenshots/player-dark.png) | [Day](screenshots/m2/player-day.png) · [Night](screenshots/m2/player-night.png) |
| Downloads | [Light](screenshots/downloads-light.png) · [Dark](screenshots/downloads-dark.png) | [Day](screenshots/m2/downloads-day.png) · [Night](screenshots/m2/downloads-night.png) |

The review images use fictional data in the production Compose views. The earlier captures use different sample books. The six new captures exclude Android system bars. Review was side by side with the private references at 390 × 844 dp. Headings use the original display face at its natural weight and width.

## Implementation

- `ui/Design.kt` and `res/` hold the palette, paper shader, typography, controls and adaptive icon. The kit supplied a bookmark in the file named ua_mark. That outline is now ua_bookmark. The 32 dp masthead uses the U path from the launcher foreground.
- `ui/Reader.kt` bridges Room, MediaController, service sleep state, the file picker and persisted settings. `Model.kt`, `Screens.kt`, `Playing.kt`, `Downloads.kt`, `Sheets.kt` and `Chapters.kt` render those values and dispatch actions. The existing sign-in check is in Preferences. Libro.fm downloads remain browser-managed.
- `Transfers.kt` checks the job generation, policy, retry deadline, total and on-disk length before applying mobile consent to one book. The Wi-Fi policy maps to Android unmetered networking. A scheduled job can still be delayed by Android. Re-selecting sources replaces partials. Retrying keeps valid partials. Repeat local imports compare the ordered document URIs and available size and modification metadata via private hashes. This applies to new imports and cannot recognize all renamed or moved duplicates.
- Package ID, signing configuration and Room schema are unchanged. The local build and review images use Vault Alarm Regular, Atkinson Hyperlegible Regular and Bold, and Berkeley Mono Regular. Run `tools/import-fonts` once from the repo root to populate the Git-ignored OTF resources from `../fonts`. The build selects `src/localFonts` when the files are present and `src/systemFonts` on a clean public checkout. The five fictional illustrations are androidTest assets.
- On the darkest pixel of the supplied tile over day paper, ink measured 7.41:1 and the kit accent 2.83:1. The stronger day text accent #852307 measured 4.71:1. The night accent measured 5.84:1. The day play glyph measured 4.34:1 against the disc. The original signal color remains on the mark and graphic accents. Labels and selection cues accompany color.

## Reproduce

Use Linux, JDK 21, SDK 36, Gradle 8.13 and the checked-in version catalog. Warm the SDK and Gradle cache once. The screenshot targets use Gradle offline and run all instrumentation tests. They require an isolated emulator and replace its matching debug and test APKs with adb install -r. They never uninstall the app or clear its data.

Use AOSP Android 14 x86_64 system image r04, build UE1A.230829.036.A1, SwiftShader indirect, portrait, en-US, default display and font scales, 320 dpi. The test renders a 780 × 1688 px content area inside a taller window. Set the serial to your disposable emulator.

```sh
nix develop
if test -f "$PWD/.android/debug.keystore"; then export ANDROID_USER_HOME="$PWD/.android"; fi
make setup test lint build
./gradlew :app:assembleDebugAndroidTest
export ANDROID_SERIAL=emulator-5578
adb shell wm size 780x1960
adb shell wm density 320
make screenshots
```

Inspect `app/build/review/` after a mismatch. Only run `make record-screenshots` to replace all six reviewed PNGs after intentional changes. The original fonts use `docs/screenshots/m2`. Public builds without those files use a separate set under `app/src/androidTest/goldens/system` so they cannot overwrite the design captures. Verification compares Android PNGs byte for byte with the reviewed Android files. Rendering can differ on other OS builds or GPU backends.

## GrapheneOS smoke test

Use a phone with USB debugging authorized and the same debug signing key as the installed app. Keep the original keystore. If Android rejects the signature, stop and recover that key. Uninstalling deletes private media and listening history.

```sh
nix develop
if test -f "$PWD/.android/debug.keystore"; then export ANDROID_USER_HOME="$PWD/.android"; fi
make build
adb devices -l
read -r -p "Phone serial " ANDROID_SERIAL
export ANDROID_SERIAL
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n dev.getmoist.unabridged/.MainActivity
```

1. Confirm existing books and saved positions. On first run choose files, select one M4B and confirm Import. Wait for On device. Tap the title and Play.
2. Seek within a chapter, add a bookmark, change speed and set sleep to the end of the chapter. Collapse Player, open Downloads and pause in the mini player. Check lock-screen controls and Bluetooth output.
3. With playback paused and no transfers running, enable airplane mode. Run the following commands, tap Resume and check the position and bookmark.

```sh
adb shell am force-stop dev.getmoist.unabridged
adb shell am start -n dev.getmoist.unabridged/.MainActivity
```

4. Restore networking. For a direct authorized HTTPS file, start with unmetered only and interrupt Wi-Fi while mobile data is available. Check the saved bytes and cancel the mobile prompt. Confirm only if willing to use mobile data. Verify the global preference and the single offline copy. Browser downloads must finish in the browser before import.

## Evidence from the disposable AVD

The baseline debug build, lint and 32 JVM tests passed before the redesign. Instrumentation covers the synthetic encrypted-session test, launcher foreground and monochrome mask containment, empty and browser-owned states, file selection, filtering, Player entry and exit, seek, bookmark restore, sleep, mini-player pause, missing artwork, long metadata at 360 dp and 200% font, unknown total and the Wildwood recovery flow. The 296 MB of 800 MB case uses test data. Cancel emitted no transfer action. A double tap emitted one book-specific override for the 504 MB remaining. Separate JVM tests exercise stale generations, changed byte counts, policy and retry deadlines.

A separate debug run used `python3 tools/fixture.py --drop`, `adb reverse tcp:8787 tcp:8787` and **+ → Download test audio** on the emulator. The first GET returned 200, broke at 6,348,973 bytes and the next returned 206 from exactly that offset. One 17,159,387-byte audio file was published. Its SHA-256 was `ef1da43c8e57a4320aefc493f22d2d14080c196d713fefe074ed292d6303a92a`. Media3 played Morning walk. After a force-stop with both Wi-Fi and data disabled, Resume restored the saved position and chapter time advanced. A separate Files import of the 382,171-byte M4B worked offline. Picking the same document again kept the same entry count. Forced Night survived a cold launch. An active search for Morning and its results survived rotation into landscape. A second check at 360 dp with Android font scale 2.0 exposed an awkward wrap in the Downloads label. Compact navigation now gives that destination a larger share of the row.

No physical GrapheneOS phone, live sign-in, purchase, carrier transfer, TalkBack session, Bluetooth route or audible output was tested. The emulator ran without host audio. The screen tests inject controller events and transfer state. Use the phone checklist for actual hardware behavior.

The final Nix run built `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/release/app-release-unsigned.apk`. All 34 JVM tests, four Python checks and eight instrumented tests passed. Lint reported 0 errors and 25 warnings, covering dependency versions, the exported media session, storage checks and Kotlin extension suggestions. The compiler also flags two older system bar color setters used for the Android 14 sheet window. Local APKs include the four original OTFs. Prototype HTML, embedded webfonts, fictional covers, demo recordings and the loopback fixture URL stay outside the release APK. No production signing or publishing was performed.

Screenshot navigation uses semantic clicks to eliminate a one-level RGB fluctuation during the Downloads tab ripple. The other behavior tests still exercise touch. The reviewed night Downloads capture uses the settled background.
