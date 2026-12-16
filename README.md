# ColorOS Live Lyrics Bridge

[![Build Debug APK](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge/actions/workflows/build-debug.yml/badge.svg)](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge/actions/workflows/build-debug.yml)
[![Latest release](https://img.shields.io/github/v/release/Andrea-lyz/ColorOS-Live-Lyrics-Bridge)](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge/releases/latest)

Language: English | [简体中文](README.zh-CN.md)

<p align="center">
  <img src="GIF.gif" alt="ColorOS lock-screen lyrics demo" width="360">
</p>

Bring lyrics from more music apps to the native ColorOS / OPlus lock-screen lyric page.

This is not a floating overlay. It passes a player's full lyric timeline to the system UI, keeping the ColorOS look, transitions, and always-on display while adding word-by-word highlighting, translations, and appearance controls.

> Current release: **v5.2.1** ([release notes](.github/release-notes/5.2.1.md)).

## What it does

- Shows full lyrics on the native ColorOS lock screen and AOD lyric page.
- Supports line-timed lyrics, word-by-word highlighting, and translations when the player provides the required data.
- Offers an optional Salt Player-style character float-up animation that follows the reveal front; ordinary line-timed lyrics use it when Line-timed lyric progress is enabled.
- Wraps or smoothly browses long lines instead of shrinking them into tiny text.
- Lets you adjust active, unrevealed, translation, and inactive lyric brightness independently, including top/bottom edge fading and an optional extra inactive-row fade.
- Also controls color, glow, blur, text size, weight, alignment, scaling, motion, lyric-row spacing, and wrapped-line spacing.
- Includes Default, Soft, Vivid, and Minimal presets with a live preview.
- Remembers translation choices per player and can hide leading title, credit, and copyright lines.
- Can keep the screen awake while lyrics are visible, either indefinitely or for a chosen duration.
- Preserves the media card's original previous, play/pause, next, and other controls.
- Handles rapid track changes, pause/resume, AOD transitions, repeated lines, and long CJK text more reliably.
- Comes with a management app: Home, Store, Appearance and Status tabs, a first-run setup checklist, and a launcher icon you can hide from Home.
- Provider store: a signed catalog, downloads checked before the system installer takes over, the LSPosed enabled state of each Provider, a one-tap scope request for dedicated Providers, and optional update reminders (off by default).
- The Status tab shows per feature whether it is in effect and why; an enhancement that fails repeatedly pauses on its own and falls back to the official look without affecting the others.

Optional dynamic artwork: install the
[Dynamic Artwork Provider](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Providers/blob/main/artwork-provider-am/README.md)
from the Bridge store, then pick and authorize it in Bridge under Appearance → Dynamic artwork; the small
lyric cover and the large cover then play the current song's square motion artwork. On C17 it also
drives a synchronized mirrored background and artwork-based glow colors. The motion cover frame rate is
adjustable from 10 to 30 fps: lower saves battery, higher is smoother (default 30 fps, the video's
original rate). Without the Provider the lock screen keeps the official static cover; AOD always uses
the static cover.

## Before you install

This module is intended for devices that meet all of these requirements:

- Root access and an LSPosed / LSP manager with **libxposed API 102** support.
- A ColorOS / OPlus system image that already includes the native lock-screen lyric page.
- An understanding that a major system or player update may require a compatibility update.

The APK has a minimum Android API level of 26, but that does not mean every Android 8.0+ device is compatible. The deciding factor is the private OPlus SystemUI implementation on the device. 5.0 is device-accepted on ColorOS 17 (PJZ110); other known builds of SystemUI 16.99.12 / 17.99.02 and SystemUIPlugin 16.001.002 / 17.000.002 were checked for static compatibility, and other models are not verified. 5.2.1 adds ColorOS 17.0.2 (17.0.2.300, SystemUI 17.99.02.1020), device-checked on the same phone. OnePlus, OPPO, and realme devices may behave differently even when their system interfaces look similar.

If the ROM has no native lock-screen lyric page, this module will not create a separate floating lyric window.

## Architecture and player compatibility

Bridge runs only in `system` and `com.android.systemui`. It no longer enters player processes or receives private Provider broadcasts. Each independent Provider writes lyrics into the player's own `MediaSession` / `MediaMetadata["lyricInfo"]`; Bridge consumes that native ColorOS data and adds styling, word rendering, translation controls, AOD support, and compatibility enhancements.

Providers and Bridge can be installed independently:

- Provider only: ColorOS SystemUI can consume the player's native `lyricInfo` directly.
- Provider plus Bridge: Bridge adds generic enhancements without submitting a second lyric payload.
- Each Provider is an independent Root / LSPosed module using libxposed API 102 and static scope, installed and updated from the Bridge store at its own version.

| Player | Provider module | Lyric capability |
| --- | --- | --- |
| Salt Player | `player-salt` | Word timing, translations, public translation CustomAction |
| ConePlayer (standard and Google Play) | `player-cone` | Full timeline, translations, public translation CustomAction |
| KuWo Music | `kuwo-music` | Appends word timing and translations to official `lyricInfo` |
| LX Music (ToSide / Walnut) | `player-lx` | Word timing, translations, Bluetooth identity and artwork compatibility |
| Poweramp | `player-poweramp` | Sidecar `.lrc` / embedded tags and translations |
| KuGou Music / Concept | `player-kugou` | Appends word timing and type-1 translations to the official payload |
| QQ Music | `player-qq` | Appends word timing and translations; QQ Music HD is out of scope |
| NetEase official / Honor / modified 9.0.40 | `player-netease` | Official append or profile-selected constructed word timing and translations |
| Apple Music | `player-apple` | JNI TTML word timing and translations |
| Spotify | `player-spotify` | Line- or word-timed Color Lyrics; no translations |
| QiShui Music | `player-qishui` | Host TrackLyric / cache fallback with word timing and translations |
| Universal Player | `universal-provider` | Select target MediaSession players in its app; system-server lyric enrichment |
| Readify AI | `player-readify` | Event-driven sentence windows for online read-aloud ([details](docs/SENTENCE_WINDOWS.md)) |

The Universal Player Provider runs only in `system_server`; select its target players in its own app.
Disable Bluetooth/car-lyrics or similar player functions while using it, because those title-overwrite
paths are currently incompatible. This table describes the current implementation and validation
scope, not permanent compatibility with every future player release.

Since 5.0 Metrolist no longer has a dedicated Provider; the Universal Player Provider is the suggested replacement.

### Universal Player Provider

`Provider-Universal` is for players without a dedicated adapter that still expose a normal Android
`MediaSession`. It is not an automatic hook for every app: the module lives only in `system_server`,
and only packages explicitly selected in its settings app enter observation, lyric lookup, and
metadata enrichment. Unselected music, video, and other media apps are left untouched.

After installation, open **Universal Player Provider**, select target apps from the player list, and
then choose lyric-source priority, word timing, translations, raw lyrics, and diagnostics as needed.
It preserves the host's existing metadata and appends only the standard `MediaMetadata["lyricInfo"]`
payload to a selected active MediaSession. With Bridge installed, Bridge still owns SystemUI styling,
AOD behavior, and translation-control enhancements.

Do not enable a dedicated Provider and Universal Provider for the same player. Some Bluetooth or
car-lyrics features overwrite the media title with the current lyric line; disable them while using
Universal Provider, or first-track matching, caching, and track-change recognition may be unreliable.
For issues, provide sanitized Provider/Bridge logs, the selected package, and reproduction steps—never
complete lyrics, cookies, tokens, or personal media paths.

Bridge provides package-only SystemUI lyric-entrance, media-history, and AOD compatibility for
Halcyon (`com.ella.music`), Flamingo (`yos.music.player`), QZ Music (`love.qz.music`), and
PrismMusic (`com.lg.sllocalmusic`). This is not lyric-source admission: each player must still
publish standard `lyricInfo` from its own MediaSession. Old in-app v4 broadcasts are not accepted,
and no additional Provider APK is required.

## Installation

1. Install `ColorOS-Live-Lyrics-Bridge-<version>.apk`, enable it in LSPosed and keep its scope limited to `system` and `com.android.systemui`.
2. Open the Bridge (launcher icon or LSPosed module settings) and install the dedicated Provider for your player, or the Universal Player Provider, from the **Store**.
3. Enable that Provider in LSPosed. A dedicated Provider can request its scope from its store card; select only its matching music app. For Universal Player, choose target players in its app.
4. Restart the player and SystemUI. Reboot after the first installation or any scope change.
5. Do not let an old Lyricon Provider and a Provider from this project hook the same player.

Since 5.0 the Bridge Release contains only the Bridge APK. Providers are released from the Providers repository at their own versions and distributed through the Bridge store's signed catalog.

For a 3.8.x upgrade, old/new application IDs, exact Provider scopes, unsupported players, backup,
and downgrade boundaries, read [Migrating from 3.8.x to 4.0](docs/4.0/MIGRATION-3.8-TO-4.0.md).
Lyricon Providers are obtained from the
[original LyricProvider project](https://github.com/tomakino/LyricProvider); report Lyricon
display/product issues there rather than in the Bridge or Provider repositories.

## Appearance and behavior

Open the Bridge (launcher icon or LSPosed module settings) and go to lyric appearance settings from the **Appearance** tab.

Choose a preset first, then fine-tune it if needed. Changes update only the preview until you tap **Apply and save**. The settings page also includes:

- a dedicated **Lyric brightness & fading** page for active/unrevealed text, active translation and translation progress, inactive lyric/translation brightness, a follow-main switch, native RecyclerView edge-fade enable/length, and extra inactive-row fading;
- per-player translation defaults and remembered translation-button state;
- guided cleanup of title, credit, and copyright lines at the start of lyrics;
- progress effects for line-timed lyrics and translations;
- a character float-up animation in the style of Salt Player: unsung characters rest below the baseline and rise to it as the reveal front reaches them, with an adjustable amount and off by default; it works with word-timed lyrics and with ordinary line-timed lyrics when Line-timed lyric progress is enabled, and is disabled on the low frame rate always-on display;
- vertical browsing for long lyrics and horizontal scrolling for long translations;
- 60 / 90 / 120 Hz lyric redraw limits;
- keep-screen-awake control with an optional custom duration.

The refresh-rate setting limits lyric drawing only. It does not force the display to remain at a high refresh rate.

The four presets explicitly own the new brightness and fading fields. Changing any preset-owned color, typography, motion, brightness, or fading value marks the result as **Custom**. Soft and Vivid retain the legacy 90% inactive-row fade that previously followed blur/scaling; Default and Minimal leave the extra row fade off.

The **Appearance** tab has a separate **Bridge configuration backup & restore** entry. It copies and restores both Bridge preference domains, covering the main UI, global/per-player translation settings, opening-cleanup rules and corrections, debug settings, and settings language. A full reset is available there after confirmation. Downgrading from a schema-v3 build is not lossless: older codecs may reject the saved configuration, so create a complete Bridge backup first and be prepared to reset the older app's settings.

See [Bridge 4.0 lyric visual controls](docs/4.0/LYRIC-VISUAL-CONTROLS.md) for the exact defaults, preset matrix, migration behavior, and downgrade boundary.

## Troubleshooting

### No lyrics appear at all

Open the Bridge **Home** and **Status** tabs first: check that the Bridge module is running, that the matching Provider is enabled in LSPosed, and why a feature is not in effect. Then check that the ROM has the native lyric page and that the Bridge keeps its recommended scope. Force stop and reopen the player; reboot the device if the issue remains.

### Line lyrics work, but word highlighting or translations do not

The current player or track probably supplies line-timed lyrics only. Word timing and translations cannot be generated from nothing; they must exist in the lyric source. The current Spotify Provider intentionally supplies original lyrics only.

### The previous track remains visible, or “No lyrics” appears after switching tracks

Update the Bridge and your Providers to their latest store versions, and make sure only one Provider is enabled per player (a dedicated Provider or the Universal Player Provider, not both). Then force stop the player and restart SystemUI; reboot after any scope change.

### A system update breaks the module

The ColorOS lyric page is a private vendor SystemUI feature and can change between updates. Open an [issue](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Bridge/issues) with the device model, OS version, SystemUI version, player version, and relevant LSPosed logs.

### Does the module modify music files or upload lyrics?

Bridge only reads native lyrics from the player's MediaSession and enhances their SystemUI presentation. It does not modify music files. Whether lyrics are fetched online depends on the player or its Provider.

## For player developers

If your player already has a full lyric timeline, the preferred integration is to publish the public `MediaMetadata["lyricInfo"]` payload. Users then need only the Bridge, with no player-specific Provider, and your app does not need a compile-time dependency on the module APK.

- [Player integration protocol](docs/PLAYER_INTEGRATION.md)
- [播放器接入协议（中文）](docs/PLAYER_INTEGRATION.zh-CN.md)
- [Provider adaptation guide](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Providers/blob/main/docs/4.0/PROVIDER-ADAPTATION-GUIDE.md)
- [4.0 migration guide](docs/4.0/MIGRATION-3.8-TO-4.0.md)
- [Bridge and LyricProvider responsibilities (Chinese)](docs/LYRIC_PROVIDER_BRIDGE.zh-CN.md)
- [Dynamic artwork Provider and Bridge design (Chinese)](docs/DYNAMIC-ARTWORK-PROVIDER-PLAN.zh-CN.md)
- [Dynamic artwork implementation status (Chinese)](docs/DYNAMIC-ARTWORK-IMPLEMENTATION.zh-CN.md)
- [Dynamic Artwork Provider source (lives in the Providers repository)](https://github.com/Andrea-lyz/ColorOS-Live-Lyrics-Providers/blob/main/artwork-provider-am/README.md) and its [protocol contract](artwork-contract/README.md)

## Building locally

JDK 21 is required. The app still emits Java 17 bytecode for Android compatibility.

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\scripts\validate-release-contract.ps1 -ProviderRepoRoot ..\ColorOS-Live-Lyrics-Providers
```

The debug APK is written to `app\build\outputs\apk\debug\app-debug.apk`.

## Support the project

If the project is useful to you, you can support future compatibility work through WeChat or Alipay.

<p align="center">
  <img src="PY_QR.png" alt="WeChat and Alipay support QR code" width="600" height="400">
</p>

## License and acknowledgements

Copyright 2026 Andrea-lyz. Licensed under the [Apache License 2.0](LICENSE).

The project uses [Accompanist Lyrics Core](https://github.com/6xingyv/accompanist-lyrics-core) to parse lyric timelines. Optional Providers build on the [tomakino/LyricProvider](https://github.com/tomakino/LyricProvider) ecosystem. Thanks to the authors and contributors of both projects.

Thanks as well to [Lyrico](https://github.com/Replica0110/Lyrico) and
[Lyrico-Plugins](https://github.com/Replica0110/Lyrico-Plugins) for their open-source work on
local music metadata, lyric management, and plugin-based lyric sources.

Android, ColorOS, OPlus, LSPosed, and all music-app names are trademarks of their respective owners. This project is not affiliated with or endorsed by those vendors.
