# Media Master Converter

Offline-first Android media toolkit. Minimum Android version: **Android 8.0 (API 26)**.

## Implemented in the current source
- Android Kotlin application scaffold and Android Storage Access Framework integration.
- Select multiple individual media files or recursively scan a selected source folder (up to 5,000 media items).
- Choose a separate output folder; source files are read-only and outputs are created as new files.
- Batch photo conversion to JPEG or PNG.
- JPEG compression preset (75% quality) and PNG export.
- Offline MP4 video conversion using AndroidX Media3 Transformer (H.264 video + AAC audio).
- Video compression preset requesting a 1.5 Mbps H.264 bitrate (device encoders may apply supported settings/fallbacks).
- Batch audio extraction/transcoding from video to AAC in an M4A/MP4 audio container.
- Offline person-background removal using the bundled ML Kit selfie segmentation model; exports transparent PNG.

## Known limitations / next work
- ML Kit selfie segmentation is optimized for people, not arbitrary objects/products.
- Folder scanning is capped at 5,000 media files and depends on the selected Android document provider.
- Format support and encoder performance depend on the Android device's installed codecs.
- Add output format/quality controls, progress percentage, pause/resume, and queue management.
- Add Gemini API settings and optional online AI workflows. No API key is bundled in the app.
- Add broader photo formats, image metadata/EXIF preservation, and advanced video presets.

Do not treat planned items above as implemented.

## Build
Requires JDK 17 and Gradle 8.9:
```bash
gradle --no-daemon :app:assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## GitHub Actions
Workflow: `.github/workflows/android.yml`. Runs on pushes and pull requests to `main`, and can be started manually from the Actions tab. It uploads the debug APK and source ZIP as workflow artifacts.
