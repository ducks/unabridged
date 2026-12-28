# Unabridged

An independent Android 14+ audiobook player. Import a purchased M4B or a book
spread across MP3s and MP3 ZIPs. Play the private copy offline. Standalone
HTTPS downloads require a direct, cookie-free link.

## Try one book

1. Install the debug APK on GrapheneOS. On the phone, tap **Add → Open Libro.fm library**
   and sign in there. Under **Files**, choose M4B and wait for the browser to finish.
2. Tap **Import from Files**, select the M4B in Downloads and confirm **Import**.
   For multiple MP3 ZIPs select all volumes for one book in order. Check the order
   before playing and use **Move up** in Details if necessary.
3. Tap **Downloads → Open → Play**. Turn the screen off. To test offline playback,
   pause, reboot in airplane mode, then open the book and press Play again.

The browser owns the initial Libro.fm transfer. The app cannot resume it.
For a standalone link choose **Add**, paste the audio URL, check the host and
tap Download. In Downloads, **Use any network** overrides unmetered mode.
**Select again** replaces expired access. For local recovery select only
unfinished volumes, in their original order. Close the player in Details before
removing a private copy. Progress and bookmarks stay in the library.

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

Use **Downloads → Copy diagnostic** to share only state, byte counts, time,
retry count and failure category. `make logs` filters to the app's transfer tag.
Avoid raw logcat, screenshots of link entry, private files and account details.

See [architecture](docs/architecture.md), [provider findings](docs/libro-fm.md)
and [acceptance results](docs/acceptance.md).
