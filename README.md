# Media Master Converter

Android offline-first media utility. Minimum Android version: **Android 8.0 (API 26)**.

## Current implementation
- Android project scaffold using Kotlin and Android Gradle Plugin.
- Multi-file selection through Android Storage Access Framework.
- User-selected output folder.
- Offline photo conversion to JPEG or PNG and JPEG compression.
- Original input files are read-only and outputs are created as new files.
- GitHub Actions builds a debug APK and source ZIP.

## Planned / not implemented yet
- Video transcoding and compression.
- Audio extraction from video.
- Background removal with an on-device segmentation model.
- Gemini API settings and online AI features.
- Full folder traversal, queue controls, pause/resume, and advanced format options.

These features are deliberately listed as pending rather than represented as working.

## Build
Requires JDK 17 and Gradle 8.9:
```bash
gradle :app:assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## GitHub Actions
Workflow: `.github/workflows/android.yml`. Runs on pushes and pull requests to `main`, and can be started manually from Actions.
