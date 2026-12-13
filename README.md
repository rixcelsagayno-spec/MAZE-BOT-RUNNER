# MAZE BOT RUNNER

Android Studio / GitHub Actions starter project for screen capture and OCR experimentation.

## Current status
- Android app shell and project branding: included.
- MediaProjection consent flow and foreground capture service: included.
- ML Kit text recognition pipeline: included (logs recognized text-block count).
- Accessibility service and coordinate-tap helper: included.
- Floating control panel, draggable four-corner selection rectangle, crop mapping, number sorting and automated tapping loop: NOT YET IMPLEMENTED.
- This build intentionally does not auto-tap. OCR-to-screen coordinate calibration and game-specific validation must be completed and tested first.

## Build
GitHub Actions runs `gradle assembleDebug` and uploads the debug APK as an artifact.
You can also open this folder in Android Studio and sync Gradle.

## Device setup
1. Install the debug APK.
2. Open the app and grant screen-capture permission.
3. Enable MAZE BOT RUNNER under Android Accessibility settings only if you intend to test authorized gesture automation.
4. Grant overlay permission only when an overlay UI is added.

## Important limitations
- Android may block capture for secure windows (`FLAG_SECURE`); the app cannot bypass that restriction.
- Android requires user consent for each new MediaProjection session. Stop/restart behavior must be tested on the target Android version.
- Screen orientation, display density, status/navigation bars and crop offsets must be calibrated before mapping OCR boxes to taps.
- Use only with games/apps you own or are authorized to automate. Do not rely on OCR output when digits are ambiguous.
