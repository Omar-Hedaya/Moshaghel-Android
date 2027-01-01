# Moshaghel-Android (مشغّل) — Feature Backlog & Roadmap

This backlog organizes implemented and planned features for **Moshaghel-Android** by priority.
All work follows the repository's core constraints:

- Keep upstream packages/namespaces (`dev.anilbeesetti.nextplayer`) intact for clean merges.
- Arabic-first RTL UI with bundled offline `Noto Sans Arabic` font.
- True pure OLED `#000000` dark theme (zero residual gray borders/tints when OLED mode is enabled).
- Zero added haptic feedback / vibration.
- **Prefer built-in Android APIs** (`PdfRenderer`, `MediaCodec`, `MessageDigest`, `ZipInputStream`/`ZipOutputStream`, `MediaProjection`, `MediaMuxer`) over heavy third-party SDKs to keep the `arm64-v8a` APK lightweight.

---

## P1 — Stability & Build Hygiene
- [x] Fix CI compilation and unit test issues (including `CrossFileJumpHelper` regex ordering and `MoshaghelDataBackup` field mappings).
- [x] Verify R8/ProGuard keep rules for foreground capture service, floating bubble overlay callbacks, and release shrinking.
- [x] Enforce true pure OLED `#000000` theme without residual gray card outlines or tinted containers.
- [x] Fix Quick Filter chips (`All`, `5m+`, `15m+`, `30m+`, `MKV`) to filter both videos and aggregated folders.
- [ ] Ongoing: periodic upstream sync review with `anilbeesetti/nextplayer` while preserving Moshaghel customizations.
- [ ] Ongoing: expand instrumented UI tests for RTL layout, OLED surfaces, and tab visibility restoration.

## P2 — Core & Screen Recording
- [x] Hardware-accelerated Screen Recording tab (`MediaProjection` + `VirtualDisplay` + `MediaCodec` `Surface` + `MediaMuxer`, 16-pixel ARM64 alignment, dedicated audio mixing thread).
- [x] Atomic `.tmp`-to-final file move, `MediaStore` scan, stale `.tmp` cleanup, and SAF custom capture folder selection.
- [x] VeSec-style pure OLED floating bubble overlay (`SYSTEM_ALERT_WINDOW`) with cutout-aware edge docking, start/stop, screenshot, and notification stop action.
- [x] Direct share sheet integration for VeSec / LocalSend (videos, A-B clips, `.srt` subtitles, and backups).
- [x] On-demand offline auto-subtitles pipeline (`whisper.cpp` / `sherpa-onnx` engine abstraction with pinned models, SHA-256 verification, caching, and Arabic RTL normalization).
- [x] In-app GitHub Releases auto-updater (broad SemVer lookup, `SHA256SUMS.txt` check, cached APK deduplication, metered-data guard, `skipped_update_tag`).
- [ ] Optional: bundle pre-built native `whisper.cpp` / `sherpa-onnx` JNI library artifact if APK size budget permits.

## P3 — Playback Productivity
- [x] Smart PiP controls (play/pause, ±10s skip, remembered corner position).
- [x] Subtitle Full-Text Search with instant jump to matching cue timestamp.
- [x] Timestamped Video Notes (short text notes + optional mini-thumbnail per video).
- [x] Smart Sleep Timer (duration presets, custom minutes, end of current video, end of current chapter).
- [x] Voice Clarity EQ presets and Night audio normalization mode.
- [x] Extra-Dim Night Overlay (software dimmer below system minimum brightness).
- [x] Auto-Pause on Audio Disconnect (wired headphones / Bluetooth).
- [x] Smart Series Queue ("Up Next" prompt and deterministic folder/subfolder ordering).
- [x] Hold-to-Speed Boost (`1.5x` / `2x` while holding on the player canvas).
- [x] One-Tap Local Snapshot (single backup JSON for settings, playlists, bookmarks, and notes).
- [x] A-B Loop, clean/stamped screenshots, audio-only mode, quick subtitle RTL/timing controls, dual subtitle preview, study sheet export, and decoder diagnostics overlay.

## P4 — Offline Helper Tools (`أدوات`)
All tools favor lightweight, built-in Android APIs to avoid bloating the APK:

- [x] Duplicate File Finder (size + partial hash via `MessageDigest`).
- [x] Visual Storage Analyzer (per-folder breakdown + cache/temp cleanup).
- [x] Batch Renamer (prefix/suffix, numbering, text-replace rules).
- [x] Study Scratchpad (offline notes & checklist persisted locally).
- [x] Offline Video Compressor (`MediaCodec` / `MediaMuxer` 720p/480p presets).
- [x] Lightweight PDF Viewer (`android.graphics.pdf.PdfRenderer`, OLED-friendly dark rendering).
- [x] Private Vault (PIN-protected hidden folder excluded from public gallery).
- [x] Safe Recycle Bin (app-local trash with restore and 7/15-day auto-purge).
- [x] Auto-Folder Rules (keyword rules to sort/move downloaded files).
- [x] Pomodoro Focus Timer (minimal timer with persistent notification and daily counter).
- [x] Quick Doc/Board Scanner (capture, crop, save to subject folder or PDF).
- [x] Images-to-PDF Converter (`android.graphics.pdf.PdfDocument`).
- [x] Offline QR Scanner & Generator (local encoding/decoding with no ads or tracking).
- [x] Storage/Size Estimator (estimated output size + remaining recording capacity).
- [x] Exam Countdown Tracker (local countdown cards with progress tracking).
- [x] ZIP Helper (`java.util.zip.ZipInputStream` / `ZipOutputStream` with path-traversal protection).
- [x] Smart Clipboard History (last 10–20 local entries with one-tap clear).
- [x] Metadata Stripper (remove EXIF/GPS/device metadata before sharing).
- [x] Quick Voice Memo (lightweight `M4A` recordings auto-named by subject/timestamp).
- [x] File SHA-256 Checker (`java.security.MessageDigest` verify/compare for APKs, PDFs, videos).

## Polish & UX
- [x] Tab Customizer (`إظهار/إخفاء التبويبات`) in Settings while keeping the Home tab always visible.
- [x] App Health Status Card (`مؤشر صحة التطبيق`) in Settings showing version, cache size with quick cleanup jump, battery optimization status, and `arm64-v8a` / `R8` info.
