# Moshaghel (مشغّل)

[![GitHub release (latest)](https://img.shields.io/github/v/release/Omar-Hedaya/Moshaghel-Android.svg?logo=github&label=GitHub&cacheSeconds=3600)](https://github.com/Omar-Hedaya/Moshaghel-Android/releases/latest)
[![GitHub downloads](https://img.shields.io/github/downloads/Omar-Hedaya/Moshaghel-Android/total?logo=github&cacheSeconds=3600)](https://github.com/Omar-Hedaya/Moshaghel-Android/releases/latest)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

**Moshaghel (مشغّل)** is a native Android video player written in Kotlin and Jetpack Compose, forked from the open-source [Next Player](https://github.com/anilbeesetti/nextplayer) project by [anilbeesetti](https://github.com/anilbeesetti).

It keeps a clean Material 3 interface, broad codec and subtitle support, and adds:
- Side-by-side installation (`com.omarhedaya.moshaghel`) with the original Next Player
- Arabic localization (`مشغّل`) alongside English (`Moshaghel`)
- Built-in one-tap **GitHub Releases Auto-Updater** (silent startup check + manual check in **Settings**)
- Automated signed `arm64-v8a` APK builds and GitHub Releases with `SHA256SUMS.txt`

> Please report issues specific to this fork in [Omar-Hedaya/Moshaghel-Android Issues](https://github.com/Omar-Hedaya/Moshaghel-Android/issues).

## Supported Formats

- **Video**: H.263, H.264 AVC, H.265 HEVC, MPEG-4 SP, VP8, VP9, AV1 (hardware & software decoding)
- **Audio**: Vorbis, Opus, FLAC, ALAC, PCM/WAVE, MP1, MP2, MP3, AMR, AAC, AC-3, E-AC-3, DTS, DTS-HD, TrueHD (via ExoPlayer FFmpeg extension)
- **Subtitles**: SRT, SSA, ASS, TTML, VTT, DVB

## Features

- Native Android app with a simple, ad-free Material 3 interface
- Software decoders for H.264 and HEVC
- Audio and subtitle track selection, plus external subtitles and subtitle delay
- Gesture controls (vertical swipe for brightness/volume, horizontal swipe to seek, zoom)
- Picture-in-picture mode and background playback
- Playback speed control
- Media picker with tree, folder, and file views plus search
- Network storage support (SMB / FTP / SFTP / WebDAV)
- Android TV support
- Built-in **Check for updates** via GitHub Releases

## Releases & Updates

Every push to `main` builds a signed `arm64-v8a` APK artifact in GitHub Actions. Pushing a version tag (`v*`) publishes a [GitHub Release](https://github.com/Omar-Hedaya/Moshaghel-Android/releases) with the signed APK and `SHA256SUMS.txt`.

Moshaghel checks for new releases automatically on launch and manually from **Settings → Check for updates (التحقق من التحديثات)**.

## Player Intent API

Moshaghel supports MX Player-compatible `VIEW` intents. See [PLAYER_API.md](PLAYER_API.md) for details.

## Credits & Attribution

- Based on [**Next Player**](https://github.com/anilbeesetti/nextplayer) by [anilbeesetti](https://github.com/anilbeesetti).
- Upstream open-source inspirations: [Findroid](https://github.com/jarnedemeulemeester/findroid), [Just (Video) Player](https://github.com/moneytoo/Player), [LibreTube](https://github.com/libre-tube/LibreTube), [ReadYou](https://github.com/Ashinch/ReadYou), and [Seal](https://github.com/JunkFood02/Seal).

## License

Moshaghel is licensed under the GNU General Public License v3.0 — the same license as upstream Next Player. See [LICENSE](LICENSE) for details.
