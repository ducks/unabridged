.PHONY: setup build test lint install logs release
setup:
	@test -f "$(ANDROID_HOME)/platforms/android-36/android.jar" || (echo 'Use nix develop or install Android platform 36 and set ANDROID_HOME'; exit 1)
	./gradlew :app:tasks >/dev/null
build:
	./gradlew :app:assembleDebug
test:
	./gradlew :app:testDebugUnitTest
lint:
	./gradlew :app:lintDebug
install: build
	@adb get-state || (echo 'Authorize one device or set ANDROID_SERIAL from adb devices'; exit 1)
	adb install -r app/build/outputs/apk/debug/app-debug.apk
logs:
	adb logcat -s Unabridged:I
release:
	./gradlew :app:assembleRelease

.PHONY: screenshots record-screenshots
screenshots:
	tools/screenshots verify
record-screenshots:
	tools/screenshots record
