# Glass Cam

An Android camera app with a glassmorphism UI, built with Kotlin, Jetpack
Compose, CameraX, and Room. It ships built-in camera profile presets,
bundled `.gcamx` profiles you can import, paste-import for custom profiles,
and manual overrides (ISO, exposure, focus, sharpness, saturation) layered
on top of the active profile.

Photos taken in the app are real CameraX captures saved to
`Pictures/GlassCam` in the device media store (app-specific Pictures folder
on API 24–28). The selected profile is recorded as metadata alongside each
capture; HDR+ frame merging/Libpatcher processing is **not** performed —
the profile values are applied as preview tint and capture metadata only.

## Build

Prerequisites:

- JDK 17
- Android SDK platform 35 + build-tools 35.0.0
  (Android Studio Ladybug or newer installs these for you)

```bash
# Debug APK (standard debug signing, no keystore setup needed)
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk

# Unit tests (incl. Robolectric repository tests)
./gradlew testDebugUnitTest

# Lint
./gradlew lintDebug
```

CI (`.github/workflows/build-apk.yml`) runs the unit tests and builds signed
debug + release APKs on every push/PR. The release APK in CI is signed with
a throwaway CI-generated key — **not** suitable for Play Store updates.

### Release signing (your own key)

Release signing is opt-in via environment variables. Without them,
`assembleRelease` produces an unsigned APK:

```bash
export KEYSTORE_PATH=/path/to/upload-key.jks
export STORE_PASSWORD=...
export KEY_ALIAS=upload        # optional, default "upload"
export KEY_PASSWORD=...
./gradlew assembleRelease
```

Never commit keystores or passwords (`*.jks`/`*.keystore` are gitignored).

## Architecture

Single-module app (`:app`):

| Path | Role |
| --- | --- |
| `app/src/main/java/com/example/ui/CameraScreen.kt` | Compose UI: viewfinder, shutter, config manager, manual-tuning sheet, dialogs |
| `app/src/main/java/com/example/ui/CameraViewModel.kt` | UI state, capture lifecycle, import/delete flows |
| `app/src/main/java/com/example/data/GcamRepository.kt` | Presets, `.gcamx` parsing/validation, export |
| `app/src/main/java/com/example/data/GcamConfigDao.kt` | Room DAO |
| `app/src/main/java/com/example/data/GcamDatabase.kt` | Room database (schema exported to `app/schemas`) |
| `app/src/main/assets/configs/*.gcamx` | Bundled profiles shown under “Discover .gcamx” |

Toolchain is pinned in `gradle/libs.versions.toml` (Gradle 8.9 wrapper,
AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.09.00, compileSdk/targetSdk 35).

## `.gcamx` profile format

A `.gcamx` file in this app is JSON (despite the extension). Paste one in
**Config Manager → Paste / Import Custom .gcamx**, or drop files into
`app/src/main/assets/configs/` to bundle them.

| Field | Type | Range / default |
| --- | --- | --- |
| `name` | string, required | non-blank, ≤ 80 chars |
| `description` | string | `""` → default text |
| `model` | string | default `"Pixel 8 Pro"` |
| `colorProfile` | string | default `"Pixel Neutral"` |
| `iso` | int | `0` (Auto) or 50–6400 |
| `exposureTime` | string | ≤ 32 chars, e.g. `"Auto"`, `"1/125s"`, `"2.0s"` |
| `focusDistance` | float | 0.0–1.0 (1.0 = infinity/auto) |
| `whiteBalance` | string | default `"Auto"` |
| `sharpness`, `noiseReduction`, `saturationMultiplier`, `contrastMultiplier`, `chromaNoiseReduction` | float | 0.1–3.0, default 1.0 |
| `hdrFrames` | int | 1–30, default 12 |

Out-of-range values are rejected with an explanation (your pasted text is
kept). Importing a profile whose name already exists selects the existing
profile instead of creating a duplicate.

Example:

```json
{
  "name": "LMC Cinematic V3",
  "description": "Cinema warm grading profile.",
  "model": "Sony IMX989",
  "colorProfile": "Cinematic Soft",
  "iso": 200,
  "exposureTime": "1/125s",
  "sharpness": 1.25,
  "noiseReduction": 1.35,
  "saturationMultiplier": 1.15,
  "contrastMultiplier": 1.0,
  "hdrFrames": 16
}
```

## Notes & limitations

- **Modes:** PHOTO / PORTRAIT / PRO GCAM capture stills. VIDEO currently
  shows an explanatory message instead of recording.
- **Manual tuning** (ISO/exposure/focus/sharpness/saturation) is a
  session-only override layered on the active profile; it does not rewrite
  the saved profile. “Revert” restores the profile's values.
- **Emulator:** use a system image with a virtual camera scene for a live
  viewfinder; otherwise the preview will be blank but controls still work.
- Camera permission is requested only when you tap **Authorize Camera
  Feed**; if denied permanently, the screen offers a shortcut to system
  app settings.

## License

MIT — see [LICENSE](LICENSE).
