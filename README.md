# Media Master Converter

**One Android app for photo, video, and audio tasks.** Offline-first, Android 8.0 (API 26) and newer.

## Current app functions
- Select multiple files or scan a source folder recursively (up to 5,000 media items).
- Select a separate output folder using Android's Storage Access Framework.
- Source files are read only; processed results are written as new files.
- Photo export: JPG, PNG, and WEBP.
- Photo compression: configurable JPEG/WEBP quality presets in the app.
- Video conversion: MP4 (H.264 video + AAC audio), using AndroidX Media3 Transformer.
- Video compression: H.264 export requesting a 1.5 Mbps target bitrate.
- Extract audio from video and transcode to AAC in an M4A container.
- AI-assisted offline person-background removal to transparent PNG using ML Kit selfie segmentation.
- Gemini Developer API settings with user-provided API key, selectable model name, local preference storage, and connection test.

## Important limitations (not yet complete)
- AI background removal currently segments people; it is not yet a universal object remover.
- Supported input codecs depend on Android/device decoders. Some video formats may fail on certain devices.
- Video compression currently uses a fixed target bitrate and does not yet offer resolution/codec presets.
- Folder scan limit is 5,000 media items and depends on the selected document provider.
- Gemini connection test and text generation client are active when the user supplies a valid API key and model. No API key is bundled. The Gemini API is not used for transparent cutout generation.
- Progress percentage is reported across batch items; an individual video encoder may not expose a reliable fine-grained percentage on every device.
- No claim of device-level QA until the APK has been tested on physical Android 8+ devices.

## Build
JDK 17 and Gradle 8.9:
```bash
gradle --no-daemon clean :app:assembleDebug
```

The app build produces one APK:
`app/build/outputs/apk/debug/app-debug.apk`

## GitHub Actions delivery
Workflow: `.github/workflows/android.yml`

- Cancels an older in-progress build when a newer commit is pushed.
- Ignores documentation-only changes.
- Verifies exactly one APK is produced.
- Publishes one artifact named `MediaMasterConverter-Package`.
- Inside the downloaded package:
  - `MediaMasterConverter.apk`
  - `MediaMasterConverter-source.zip`

The APK is the single installable Android application. The source ZIP is only the project source, not a second app.
