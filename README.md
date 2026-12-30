# Personal Media Saver (`v1.5.1`)

A private, local-first, zero-backend Android media-saving and offline library utility built with modern Android architecture.

## Highlights

- **9 Platform Adapters**: YouTube (including unified search & CC subtitles), TikTok, WhatsApp / WhatsApp Business Status (SAF), Instagram, Facebook, X (Twitter), Pinterest, Reddit, and SoundCloud (public progressive audio).
- **Media3 ExoPlayer Pro v2**: Offline playback and live adaptive online preview, fullscreen + `keepScreenOn`, PiP, background audio, live quality switcher, sleep timer, double-tap/swipe gestures, BiDi/RTL `.srt`/`.vtt` subtitles (remote CC + local subtitle load & export), A-B Loop, Audio Equalizer / Lecture Clarity Boost, and in-player Queue sheet.
- **Private Vault & Biometric App Lock (100% On-Device)**: Zero-dependency platform `BiometricPrompt` / `KeyguardManager` app lock, `FLAG_SECURE` screen protection, and Room `v3` isolated Private Vault stored in `filesDir/vault/` with `.nomedia` (hidden from gallery and JSON backups).
- **Offline Studio**: Zero-reencoding audio extraction (M4A/WebM), keyframe-aligned video splitting for WhatsApp Status (30s / 60s), custom range video trimmer, and embedded M4A tag editor (preserving cover art).
- **Smart Offline Library (Room `v3`)**: Favorites, custom playlists, safe non-destructive `MIGRATION_1_2` & `MIGRATION_2_3`, media-type filtering, sorting, and batch multi-select actions.
- **Download Engine & Night Schedule**: Streaming OkHttp downloads to temp cache, HTTP Range resume, adaptive `MediaMuxer` muxing, `WorkManager` night schedule deferral, and `DownloadService` foreground execution.
- **Storage Control, Backup & Diagnostics**: Live cache usage & cleanup, missing-file library scanner, offline JSON Backup/Restore (SAF, preserving device SAF folder permissions), and concurrent 9-platform `AdapterStatus` health checks.
- **Bilingual UI**: Full English (`EN`) and Swahili (`SW`) parity with System, Light, Dark, and AMOLED Pure Black themes.

## Architecture & Principles

- **100% On-Device**: Zero backend, zero cloud services, zero analytics, zero telemetry, zero ads.
- **Clean Architecture**: Pure Kotlin `:core:model`, `:core:domain`, and `:core:common` (`0` `android.*` imports).
- **Platform Adapter Pattern**: Each extractor lives in `:platform:<name>` behind `PlatformAdapter` and is wired in `PlatformModule`.
- **Scoped Storage Compliant**: Public gallery output uses `MediaStore` with `IS_PENDING` (`Movies/MediaSaver/`, `Music/MediaSaver/`, `Pictures/MediaSaver/`); WhatsApp `.Statuses` uses SAF with persisted URI permissions.

## Tech Stack

- **Language**: Kotlin 2.1.0
- **UI**: Jetpack Compose (BOM 2024.12.01), Material 3 1.3.1, Navigation Compose 2.8.5
- **Async**: Kotlin Coroutines 1.9.0, StateFlow
- **Media Playback**: Media3 ExoPlayer 1.5.1 + `ChunkedRangeDataSource`
- **Storage**: Room 2.6.1 (`v3` + `MIGRATION_1_2`, `MIGRATION_2_3`), DataStore Preferences 1.1.1
- **Networking**: OkHttp 4.12.0 (HTTPS-only, SSRF redirect guard)
- **DI**: Hilt 2.54 with KSP
- **Image Loading**: Coil Compose 2.7.0
- **Background Work**: WorkManager 2.10.0

## Module Topology

```
:app                      (Application entry, Hilt DI, Navigation graph, PiP/SAF hosts)
  ├── :feature:home       (Search bar, voice/song search, URL extraction, Continue Watching)
  ├── :feature:download   (Active queue, pause/resume/retry, night schedule banner)
  ├── :feature:history    (Smart library, playlists, Offline Studio tools, Media3 player)
  ├── :feature:status     (WhatsApp Personal/Business Status browser & audio extraction)
  ├── :feature:settings   (Preferences, cache cleaner, JSON backup/restore, health checks)
  ├── :platform:{youtube,tiktok,whatsapp,instagram,facebook,twitter,pinterest,reddit,soundcloud}
  ├── :core:download      (Queue engine, MediaMuxer, DefaultMediaToolbox, maintenance & vault repos)
  ├── :core:storage       (MediaStoreManager, TempFileManager, VaultStorageManager)
  ├── :core:database      (Room v3 entities, DAOs, MIGRATION_1_2, MIGRATION_2_3)
  ├── :core:data          (DataStore repositories)
  ├── :core:domain        (Pure Kotlin contracts & use cases)
  ├── :core:model         (Pure Kotlin domain models & AppError)
  ├── :core:network       (OkHttp provider & SSRF redirect guard)
  ├── :core:ui            (Shared M3 theme, components, EN/SW strings)
  └── :core:common        (URL validation, WebVTT/SRT parser, schedule & backup codecs)
```

## Security & Privacy

- HTTPS-only network operations with strict URL sanitization (`<= 2048` chars) and SSRF redirect protection.
- No DRM bypass, no stored credentials/cookies, zero analytics/crash reporting SDKs.
- Offline JSON backups omit device-specific SAF folder permission URIs.
