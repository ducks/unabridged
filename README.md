# Unabridged

An independent Android 14+ audiobook player. Import a purchased M4B or a book
spread across MP3s and MP3 ZIPs. Play the private copy offline. Standalone
HTTPS downloads require a direct, cookie-free link.

## Screenshots

[Native Android review and test instructions](docs/milestone-2.md). Each image opens at full size.

| Library | Player | Downloads |
| --- | --- | --- |
| [![Library in day mode](docs/screenshots/m2/library-day.png)](docs/screenshots/m2/library-day.png) | [![Player in day mode](docs/screenshots/m2/player-day.png)](docs/screenshots/m2/player-day.png) | [![Downloads in day mode](docs/screenshots/m2/downloads-day.png)](docs/screenshots/m2/downloads-day.png) |
| [![Library in night mode](docs/screenshots/m2/library-night.png)](docs/screenshots/m2/library-night.png) | [![Player in night mode](docs/screenshots/m2/player-night.png)](docs/screenshots/m2/player-night.png) | [![Downloads in night mode](docs/screenshots/m2/downloads-night.png)](docs/screenshots/m2/downloads-night.png) |

<details>
<summary>Before the native redesign</summary>


| Library | Book details | Player | Downloads | Libro.fm sign-in |
| :---: | :---: | :---: | :---: | :---: |
| [![Library in light mode](docs/screenshots/library-light.png)](docs/screenshots/library-light.png) | [![Book details in light mode](docs/screenshots/details-light.png)](docs/screenshots/details-light.png) | [![Player in light mode](docs/screenshots/player-light.png)](docs/screenshots/player-light.png) | [![Downloads in light mode](docs/screenshots/downloads-light.png)](docs/screenshots/downloads-light.png) | [![Libro.fm sign-in in light mode](docs/screenshots/login-light.png)](docs/screenshots/login-light.png) |
| [![Library in dark mode](docs/screenshots/library-dark.png)](docs/screenshots/library-dark.png) | [![Book details in dark mode](docs/screenshots/details-dark.png)](docs/screenshots/details-dark.png) | [![Player in dark mode](docs/screenshots/player-dark.png)](docs/screenshots/player-dark.png) | [![Downloads in dark mode](docs/screenshots/downloads-dark.png)](docs/screenshots/downloads-dark.png) | [![Libro.fm sign-in in dark mode](docs/screenshots/login-dark.png)](docs/screenshots/login-dark.png) |

Captured on Android 14 with fictional books and sample transfer data.
The sign-in images use a read-only preview without network access.
The app blocks screenshots of the live sign-in form.
</details>

## Experimental Libro.fm sign-in

Open **Preferences → Sign in to Libro.fm**. The app handles the password in memory and
sends it directly to Libro.fm using an unofficial password-based flow. This
gives the app access to the password during sign-in. Use the browser instead
if you prefer to keep credentials out of the app. No live login has been verified.

**Check library access** requests only the first page and reports its book
count. This does not sync purchases or sign the browser in. **Sign out on
this device** removes the local session and leaves imported audio, bookmarks
and playback progress intact. To get a book, use the browser steps below.

## Try one book

1. Install the debug APK on GrapheneOS. On the phone, tap **+ → Open Libro.fm library**
   and sign in there. Under **Files**, choose M4B and wait for the browser to finish.
2. Tap **Choose files**, select the M4B in Downloads and confirm **Import**.
   For multiple MP3 ZIPs select all volumes for one book in order. Check the order
   before playing and use **Move up** in Details if necessary.
3. Tap **Downloads → the book title → Play**. Turn the screen off. To test offline playback,
   pause, reboot in airplane mode, then open the book and press Play again.

The chapter list shows start times from the beginning of the book. The highlighted
row shows progress through the current chapter. Tap a row to seek, or use
**Go to** on longer lists to find your current chapter without changing playback.

The browser owns the initial Libro.fm transfer. The app cannot resume it.
For a standalone link choose **+**, paste the audio URL, check the host and
tap Download. In Downloads, **Use mobile data** asks for confirmation for that book alone.
**Select again** replaces expired access. For local recovery select only
unfinished volumes, in their original order. Tap a downloaded book and choose **Remove from device** to remove its private copy. Progress and bookmarks stay in the library.

## Typography

The native design uses Vault Alarm Regular for headings, Atkinson Hyperlegible Regular and Bold for text, and Berkeley Mono Regular for times and sizes. Run `tools/import-fonts` once before building to import the original OTFs from the adjacent `../fonts` collection. Pass a different collection directory as the first argument if needed. The files stay local and are included in subsequent debug and release APKs. A checkout without them builds with Android system fonts.

## Build on Linux

Use an x86-64 Linux machine with Nix and flakes. The shell accepts the Android
SDK license and enables unfree packages for that SDK. Review flake.nix first.
From the repository root run

```sh
nix develop
make setup
make test lint build
adb devices
make install
make logs
```

If flakes are disabled use
`nix --extra-experimental-features 'nix-command flakes' develop`.
For a system SDK install JDK 21, Android platform 36, build tools 36.0.0 and
platform-tools. Set JAVA_HOME and ANDROID_HOME, then use the same Make targets.
The wrapper fetches Gradle 8.13. The first build needs internet access.
Find the APK at `app/build/outputs/apk/debug/app-debug.apk`.
`make release` builds locally without release signing or publishing.

For USB installation use a data cable. On your phone, tap Build number seven
times under About phone if developer options are unavailable. In System →
Developer options enable USB debugging for the test. Unlock, connect and
authorize only your computer after comparing its RSA fingerprint. Check for
a single device in state `device`. With multiple targets run
`env ANDROID_SERIAL=your_serial make install`. Installation uses adb install -r.
Keep the same debug key for upgrades. In this working copy the first APK used
`ANDROID_USER_HOME=$PWD/.android`. Use `env ANDROID_USER_HOME="$PWD/.android" make install`
here to retain it. Fresh checkouts can use Android's normal user directory.
Never commit keystores. Uninstalling erases private audio and listening data.

In **Downloads**, tap the book title and choose **Copy diagnostic** to share
state, byte counts, retry count and failure category. `make logs` filters to the app's transfer tag.
Avoid raw logcat, screenshots of link entry, private files and account details.

See [architecture](docs/architecture.md), [provider findings](docs/libro-fm.md)
and [acceptance results](docs/acceptance.md).
