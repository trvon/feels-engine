# Feels Engine — Claim Register (`v0.11.0`)

Every Play Store and in-app claim must map to safe current wording and an
automated test, property suite, or verification script in this repository.
Update this register before changing `fastlane/metadata/android/en-US/` or
adding user-facing promises.

## Verified Claims

| Capability / Claim | Safe Current Wording | Proof (Automated Test / Script / Code) |
|---|---|---|
| Zero network access | "Zero network permission: INTERNET is removed from the app manifest. Nothing leaves the device." | `app/src/test/kotlin/dev/fengine/wallpaper/ManifestContractTest.kt` (`internetIsRemovedFromTheMergedManifest`) and `.github/workflows/ci.yml` ("Merged manifest promises"). |
| Zero broad photo permissions | "No photo library permission. Every photo comes through the system photo picker, Share from another app, or a folder you choose." | `app/src/test/kotlin/dev/fengine/wallpaper/ManifestContractTest.kt` (`noBroadPhotoPermission`). |
| Three privacy-first photo sources (Picker, Share, Followed Folder) | "Add photos via the system photo picker, Share from Google Photos (no 100-photo cap), or follow a phone folder (SAF)." | `app/src/test/kotlin/dev/fengine/wallpaper/invariants/SharePlanProperties.kt`, `FolderSyncProperties.kt`, `HealthAndGrantProperties.kt`. |
| Picker grant-cap management & screen-sized local copies | "Screen-sized local copies keep groups showing after Google Photos frees up space; picker grants stay within Android's 512-grant limit." | `app/src/test/kotlin/dev/fengine/wallpaper/invariants/PhotoCopiesProperties.kt`, `CopyPlanProperties.kt`, `HealthAndGrantProperties.kt`, `UnreadablePhotoProperties.kt`, `PhotoLifecycleProperties.kt`. |
| Rotating photo groups & schedules | "Rotate groups on home, lock, cover, or screen saver every 15 minutes to once a day, at fixed times, shuffled, or dark-at-night." | `app/src/test/kotlin/dev/fengine/wallpaper/invariants/RotationPlanProperties.kt`, `SchedulingProperties.kt`, `TimeSlotsProperties.kt`, `DarkPhotoProperties.kt`, `ChangeTriggersProperties.kt`, `schedule/RotationPlanTest.kt`. |
| Per-display & foldable inner/cover crops | "On Galaxy Z Fold devices, inner and cover screens each get their own crop, even while closed, and can show different groups." | `app/src/test/kotlin/dev/fengine/wallpaper/wallpaper/SamsungDisplaysTest.kt`, `invariants/WallpaperCropProperties.kt`, `invariants/ScreensProperties.kt`. |
| Lock-screen face-safe framing | "Keeps faces out from under the lock-screen clock where possible." | `app/src/test/kotlin/dev/fengine/wallpaper/invariants/ClockSafeProperties.kt`. |
| Motion live wallpaper & zero idle drain | "Smooth cross-fades, launcher parallax, depth zoom, and Material You colors; draws only when needed with zero idle battery drain." | `app/src/test/kotlin/dev/fengine/wallpaper/invariants/LiveEngineStateProperties.kt`, `LiveFrameProperties.kt`, `EngineRulesProperties.kt`, `MotionWatchProperties.kt`, `PaletteProperties.kt`. |
| Dynamic clock, quiet-zone placement & ambient look | "Editorial, Clean, and Stacked clock styles with face-aware quiet-zone placement, WCAG-contrasting text, optional on-device subject depth, Home-only blur, legibility scrim, and local time-of-day atmosphere." | `app/src/test/kotlin/dev/fengine/wallpaper/invariants/OverlayLayoutProperties.kt`, `SettingsCodecProperties.kt`, `wallpaper/SubjectCutout.kt`, `wallpaper/ClockRenderer.kt`. |
| Offline calendar & local automation weather hook | "Optional offline next calendar event (opt-in `READ_CALENDAR`, stays on device) and local automation weather hook (`dev.fengine.wallpaper.UPDATE_WEATHER`)." | `app/src/main/kotlin/dev/fengine/wallpaper/wallpaper/AmbientFeed.kt`, `app/src/main/AndroidManifest.xml`, `docs/privacy.md`. |
| On-device descriptions (ML Kit + Gemini Nano / label fallback) | "ML Kit labels photos once on device. Uses Gemini Nano (Google AICore) where supported, falling back to label matching elsewhere; AI refusals are never counted as matches." | `app/src/test/kotlin/dev/fengine/wallpaper/invariants/ScanPlanProperties.kt`, `OutsideProperties.kt`, `smart/AiReadinessTest.kt`, `smart/KeywordMatcherTest.kt`, `scripts/release-probe.sh`. |
| Screen saver with wireless/dock safety default | "Plays a group while charging with slow drifts and cross-fades; wireless/dock only by default." | `app/src/test/kotlin/dev/fengine/wallpaper/invariants/KenBurnsProperties.kt`, `DreamGateProperties.kt`. |
| Quick Settings tile & 1×1 Material You widget | "Advance to the next photo from Quick Settings or a 1×1 Material You home-screen widget." | `app/src/main/AndroidManifest.xml` (`NextWallpaperTileService`, `NextPhotoWidgetProvider`), `app/src/test/kotlin/dev/fengine/wallpaper/ui/DesignLanguageTest.kt`, `ui/StatusLineTest.kt`. |
| Release-build R8 stability for ML Kit / AICore | "Minified release builds preserve ML Kit / Gemini Nano status checks without R8 crashes." | `scripts/release-probe.sh`, `app/proguard-rules.pro`, `.github/workflows/ci.yml`. |

## Claims Not Made (Guardrails)

- **No whole-library automatic scanning:** Android's photo policy and the app's privacy contract prohibit `READ_MEDIA_IMAGES`. Never claim automatic background scanning of the full Google Photos or device gallery.
- **No guaranteed Gemini Nano on every phone:** Gemini Nano requires a supported device and Google AICore; always state the local label-matching fallback.
- **No remote weather or cloud sync:** Weather text arrives only via the local automation broadcast hook; never claim built-in weather fetching.
- **No wallpaper undo:** Android 14+ prevents third-party apps from reading back the previous wallpaper; never claim one-tap restore of a prior third-party wallpaper.
- **No exact-minute alarm guarantees:** Rotation uses WorkManager (15-minute floor) and inexact alarms by design; never claim exact-to-the-second scheduling.
