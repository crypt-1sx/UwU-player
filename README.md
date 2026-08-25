<p align="center">
  <img src="assets/icon.jpg" width="160" height="160" alt="UwU Player Icon" style="border-radius: 32px;" />
</p>

<h1 align="center">UwU Player</h1>

<p align="center">
  <b>Modern • Dynamic • Glassmorphic Music Player for Android</b><br/>
  <i>A fluid, wallpaper-aware player built with Jetpack Compose & Media3</i>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.1.0-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-BOM_2024.09.02-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Compose" />
  <img src="https://img.shields.io/badge/Material%203-Expressive-757575?style=for-the-badge&logo=materialdesign&logoColor=white" alt="Material3" />
  <img src="https://img.shields.io/badge/Media3-1.4.1-FF3D00?style=for-the-badge&logo=android&logoColor=white" alt="Media3" />
</p>

<p align="center">
  <img src="https://img.shields.io/badge/minSdk-26-3DDC84?style=flat-square&logo=android" alt="minSdk 26" />
  <img src="https://img.shields.io/badge/targetSdk-36-3DDC84?style=flat-square&logo=android" alt="targetSdk 36" />
  <img src="https://img.shields.io/badge/Compose-Haze%20%7C%20Liquid%20Glass-7B61FF?style=flat-square" alt="Glass" />
  <img src="https://img.shields.io/badge/License-MIT-lightgrey?style=flat-square" alt="License" />
</p>

---

## ✨ Screenshots

<p align="center">
  <img src="screenshots/screenshot-01.jpg" width="260" alt="Library & Player" />
  &nbsp;&nbsp;&nbsp;
  <img src="screenshots/screenshot-02.jpg" width="260" alt="Now Playing - Glass Card" />
</p>

<p align="center">
  <i>Left: Frosted library with tab navigation & mini-player • Right: Expanded glass player with dynamic palette</i>
</p>

---

## 🌸 About

**UwU Player** is a modern, open-source local music player for Android that turns your music library into a living, breathing glass interface.

Unlike generic players, UwU adapts to *your* music — extracting vibrant palettes from album art via `Palette` + HSV boosting, blurring your wallpaper as a backdrop, and tinting the entire UI with fluid **Haze** blur and **Liquid Glass** refraction. Every track feels unique.

> Built 100% in **Kotlin** + **Jetpack Compose**, with zero XML layouts.

## 🚀 Features

### 🎨 UI / UX — Glassmorphism Done Right
- **Liquid Glass Cards** — `Haze` + `Liquid` library for frosted, refractive surfaces (`frost`, `tint`, `refraction`)
- **Dynamic Wallpaper Background** — blurred wallpaper downsampled to 20% for RAM efficiency (`WallpaperLoader`)
- **Adaptive Atmospheric Tint** — accent color darkened by 45% HSV brightness, fades with sheet drag progress
- **Seamless Sheet Morphing** — `BottomSheetScaffold` with drag-synced blur (0 → 25dp), dim overlay & alpha transitions
- **Edge-to-edge Immersive** — transparent status/nav bars via `WindowCompat.setDecorFitsSystemWindows(false)`
- **Animated Content** — `AnimatedContent` + `animateColorAsState` for song transitions & palette shifts (300ms tween)

### ▶️ Playback — Media3 Power
- **ExoPlayer + MediaSessionService** — background playback, notification controls, `mediaPlayback` foreground service
- **Full Controls** — Play/Pause (buffering-aware), Next/Prev, Shuffle, Repeat `OFF → ONE → ALL`, Seek via `GlassProgressSlider`
- **Gapless Queue** — `setMediaItems()` with index preservation, `playWhenReady` sync
- **Progress Persistence** — saves `last_song_id` + `last_position` every second via `SharedPreferences`
- **Audio Focus & Lifecycle** — `MediaController` via `SessionToken` & `ListenableFuture`

### 📚 Library & Organization
- **Smart MediaStore Query** — filters `IS_MUSIC != 0 && DURATION >= 30s` at SQL level, ignores ringtones
- **Tabs** — `SONGS` / `FAVORITES` / `PLAYLISTS` with `HorizontalPager`
- **Playlists** — create, rename, add/remove songs, persistent via `Gson` + `SharedPreferences`
- **Favorites** — heart animation (`spring` bouncy scale 1.2x), filtered collection
- **Multi-Select Mode** — long-press selection bar with Add to Playlist / Share / Delete / Remove
- **Search + Sort** — debounced (120ms) filter on `Dispatchers.Default`, sort by `NAME (A-Z)` / `DATE_ADDED` / `RECENTLY_PLAYED`
- **Edit Mode** — inline title editing + album art picker (`GetContent` image/*) with `takePersistableUriPermission`
- **Scoped Storage Delete** — `RecoverableSecurityException` → `IntentSender` flow for Android 10+

### 🎯 Personalization & Extras
- **Palette Extraction** — `ColorExtractor` with `maximumColorCount(8)` + HSV boosting (saturation >0.35, brightness 0.4-0.95), grayscale detection (<0.08 → fallback)
- **Palette Cache** — LRU (100 entries) in-memory + `palettePrefs` disk cache (`dominant,vibrant,muted,accent,accentSurface`)
- **Sleep Timer & Stats** — listening time tracking, sleep timer auto-pause
- **BottomSheet States** — `Hidden` (no song) → `PartialExpand` (mini-player 96dp) → `Expanded` (full player)

---

## 🛠️ Tech Stack

| Layer | Technology |
|---|---|
| **Language** | Kotlin 2.1.0, Java 17, Coroutines 1.8.1 |
| **UI** | Jetpack Compose BOM 2024.09.02, Material3, Material Icons Extended, Activity Compose 1.9.3 |
| **Glass Effect** | `dev.chrisbanes.haze:haze:1.6.0`, `haze-materials`, `io.github.fletchmckee.liquid:liquid:1.0.0` |
| **Playback** | `androidx.media3:media3-exoplayer:1.4.1`, `media3-session`, `media3-ui` |
| **Images** | Coil 2.7.0 (`coil-compose`), Palette KTX 1.0.0 |
| **Persistence** | SharedPreferences + Gson 2.11.0 |
| **Architecture** | MVVM — `AndroidViewModel` + `StateFlow` + `collectAsStateWithLifecycle` |
| **Build** | AGP 8.8.0, Gradle KTS, Version Catalog (`libs.versions.toml`) |

---

## 📁 Project Structure

```
UwU-player/
├── app/src/main/
│   ├── java/com/glass/player/
│   │   ├── GlassPlayerApp.kt          # Application class
│   │   ├── MainActivity.kt            # Permission handling + edge-to-edge
│   │   ├── PlaybackService.kt         # MediaSessionService + ExoPlayer
│   │   ├── ui/
│   │   │   ├── components/            # BlurredBackground, GlassComponents, ProgressSlider
│   │   │   ├── screens/               # PlayerScreen (1700+ lines, scaffold + tabs)
│   │   │   └── theme/                 # GlassTheme (colors, shapes, typography)
│   │   ├── util/
│   │   │   ├── MusicRepository.kt     # MediaStore query
│   │   │   ├── ColorExtractor.kt      # Palette → ExtractedPalette
│   │   │   └── WallpaperLoader.kt     # Downsampled wallpaper bitmap
│   │   └── viewmodel/
│   │       └── PlayerViewModel.kt     # UI state, queue, palette cache, filters
│   └── res/
│       ├── drawable/                  # default_album_cover, player_banner
│       └── mipmap-anydpi-v26/         # Adaptive icon
├── assets/icon.jpg                    # App icon
├── screenshots/                       # Store screenshots
└── gradle/libs.versions.toml          # Version catalog
```

### Design Tokens — `GlassTheme.kt`
```kotlin
GlassColors  // surfaceUltraThin (10%) → surfaceThick (40%), borderGlow, textPrimary/Secondary
GlassShapes  // cardRadius 28dp, pill 50dp, albumArt 20dp
GlassElevation // card 24dp, miniPlayer 16dp
GlassTypography // titleLarge 22sp Bold -0.5ls, timeCode Monospace
```

---

## 🏗️ Getting Started

### Prerequisites
- Android Studio Ladybug+ / Hedgehog+
- JDK 17
- Android SDK 36, minSdk 26 (Android 8.0+)

### Clone & Build
```bash
git clone https://github.com/crypt-1sx/UwU-player.git
cd UwU-player

# Debug build (minified with ProGuard)
./gradlew assembleDebug

# Release
./gradlew assembleRelease

# Install on connected device
./gradlew installDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`

### Permissions
Declared in `AndroidManifest.xml`:
```xml
READ_MEDIA_AUDIO          # Android 13+ — audio files
READ_MEDIA_IMAGES         # Android 13+ — album art
READ_EXTERNAL_STORAGE     # Android ≤12 (maxSdkVersion 32)
FOREGROUND_SERVICE_MEDIA_PLAYBACK
FOREGROUND_SERVICE
```

Runtime request is handled in `MainActivity` with `RequestMultiplePermissions` + `StartIntentSenderForResult` for deletions.

---

## 🎨 How Dynamic Theming Works

1. **Wallpaper** is loaded via `WallpaperLoader` → downsampled 0.2× (8 MB → ~160 KB)
2. On song change, `PlayerViewModel.loadAlbumArtPalette()`:
   - Checks LRU cache → `palettePrefs` disk → else Coil loads `100×100` bitmap (hardware `false`)
   - `ColorExtractor.extractFromBitmap()` runs `Palette` (8 colors) on `Dispatchers.Default`
   - HSV correction boosts dull/dark palettes, detects grayscale → fallback to wallpaper palette
3. `titleColor` animates via `animateColorAsState(tween 300ms)`, tint computed via `colorToHSV(value * 0.55)`
4. Drag progress (`0..1` from `BottomSheetScaffold.offset`) drives: blur `0→25dp`, tint alpha `0→0.45`, dim `0→0.3`

---

## 🗺️ Roadmap

- [ ] Equalizer (Media3 `LoudnessEnhancer` / `BassBoost`)
- [ ] Lyrics (LRC) sync & display in glass card
- [ ] Folder browser & album grid
- [ ] Queue drag-reorder
- [ ] Themes (light / amoled / pastel)
- [ ] Tag editor (ID3 write via `MediaStore` `UPDATE`)

---

## 🤝 Contributing

Contributions are welcome! 

1. Fork the repo
2. Create a branch: `git checkout -b feature/cute-feature`
3. Commit: `git commit -m "feat: add cute feature"`
4. Push & open a PR

Please follow Kotlin code style & run `./gradlew lint` before PR.

---

## 📄 License

No license file yet — consider adding `MIT` or `GPL-3.0`.  
Until then, all rights reserved to [@crypt-1sx](https://github.com/crypt-1sx).

---

## 🙏 Acknowledgements

- [Haze](https://github.com/chrisbanes/haze) by Chris Banes — natural blur
- [Liquid Glass](https://github.com/fletchmckee/liquid) — refraction
- [Coil](https://coil-kt.github.io/coil/) — image loading
- [Media3](https://developer.android.com/jetpack/androidx/releases/media3) — modern playback

---

<p align="center">
  <b>Made with 💜 & a little UwU energy</b><br/>
  <sub>Star ⭐ the repo if you like the glass!</sub>
</p>
