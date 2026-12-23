<!-- README.md v1.9.25 | author: Peter | copyright (c) 2026 Peter
     created: 2026-12-16T09:30:13+08:00
     updated: 2026-12-23T17:24:32+08:00
     desc: Show the current Android and Ubuntu interfaces, including the desktop mini player. -->

# PPlayer · 纯听

**English** · [简体中文](README.zh-CN.md)

**[Noncommercial use only](LICENSE)**

**[Download the latest Android APK](https://github.com/PeterChenJian/PPlayer/releases/latest/download/PPlayer.apk)** · [Release notes and checksums](https://github.com/PeterChenJian/PPlayer/releases/latest) · [All releases](https://github.com/PeterChenJian/PPlayer/releases)

On GitHub, open the release marked **Latest** and look for `PPlayer.apk` under **Assets**. You can verify your download against `SHA256SUMS.txt` before installing.

The **P** in **PPlayer** stands for **Pure**. The full name is **Pure Player**.

*Just Listen. Nothing Else.*

**Local audio player · Free forever · No ads · No account required**

Pick a song from your device or resume where you left off. Watch the record spin, or swipe left to see the frequency spectrum move with the music.

PPlayer plays audio files on your device and a few built-in demo tracks. There are no download fees, subscriptions, paid upgrades or streaming services. The Android app requests no internet permission.

## Android player

<p align="center">
  <img src="docs/player.png" width="32%" alt="Vinyl player during playback" />
  <img src="docs/spectrum.png" width="32%" alt="Live spectrum with the yellow HIGH band" />
  <img src="docs/playlists.png" width="32%" alt="Current track highlighted in the playlist" />
</p>

## Desktop player

These screenshots show PPlayer on Ubuntu. Windows and macOS use the same two-pane layout.

<p align="center">
  <img src="docs/desktop-vinyl.png" width="49%" alt="Desktop vinyl player with the playlist open" />
  <img src="docs/desktop-spectrum.png" width="49%" alt="Desktop spectrum with the playlist open" />
</p>

**Always-on-top mini player** · The spectrum stays live even when the main window shows the record.

<p align="center">
  <img src="docs/desktop-mini.png" width="510" alt="Always-on-top mini player with a live spectrum and five controls" />
</p>

## Downloads for desktop, iPhone and iPad

[GitHub Releases](https://github.com/PeterChenJian/PPlayer/releases/latest) provides a Windows x64 installer, an Ubuntu amd64 DEB and macOS installers for Apple silicon (arm64) and Intel (x64). For iPhone and iPad, only the Xcode project is available.

See the [installation, build and testing guide](ports/README.md) (in Chinese). The APK above is for Android only.

## Play local audio on Android

1. Tap the playlist icon on the right of the player. Choose an existing playlist or tap **New**. Tap a playlist name to browse its tracks, or tap ▶ beside it to close the panel and resume playback.
2. Tap **Add file** or **Add folder** and select audio using the Android file picker. PPlayer reports encrypted or unreadable files it skips. Supported formats depend on your device’s decoders.

   Play new tracks as they appear. Once scanning finishes, the progress bar shows the remaining time estimate. Cancelling keeps tracks already added. Select the same folder again to add missing files to this playlist. Existing entries stay in place, and files with the same name in different folders are kept separately.

3. Tap a track to play it. While a file opens or buffers, tap the spinner to cancel. Drag the seek bar, jump five seconds in either direction, skip tracks, or cycle through repeat off, repeat all, repeat one and shuffle. The media notification lets you control playback with the screen locked.
4. Each playlist remembers its track, position, playback state, repeat mode and speed. Even the same track can have a different position in each playlist. When you switch back or reopen the app, a playing list resumes and a paused list stays paused. New playlists wait for you to start playback. Deleting a playlist clears its saved position.
5. Tap the speed next to the repeat mode to change it from 0.5× to 2×. This requires Android 6.0 or later and a compatible decoder.

**Display and language**  
Swipe across the upper half of the player to switch between vinyl and spectrum views. PPlayer remembers your choice. Under **Playlists → Language**, follow the system setting or choose 简体中文, 繁體中文, English, 日本語, 한국어, Español or Français. Track titles and custom playlist names keep their original spelling.

**Permissions and data**  
Playlists and playback positions stay on your device. Android requires audio recording permission for the main player’s live spectrum. Playback, the turntable and the home screen widget work without it. Uninstalling removes private app data, so back up anything important first.

## Android home screen widget

<img src="docs/widget.png" width="420" alt="PPlayer widget on an Android 14 emulator" />

Long-press an empty area of the home screen, open **Widgets**, and drag **PPlayer** or **纯听** onto the screen. On supported launchers, you can also tap the version number at the bottom of the player and choose **Add widget**.

The widget uses a 4 × 1 grid by default. The Android widget samples the current local track at the playback position and displays nine live bands without microphone access. Sampling stops when the screen is locked. The launcher controls the visible refresh rate. Apple widgets show separate playing and idle icons. Tap the spectrum or title to open the player. From left to right, the controls are previous track, back five seconds, play or pause, forward five seconds and next track.

If your launcher still reserves two rows after an update, long-press the widget to resize it or add it again. The widget and app share a playback queue and resume position across restarts.

## Installation and upgrades

The Android package name is `net.tech30.pplayer`. If your previous app has a different package name, Android treats the two as separate apps. You can keep both installed. Playlists and positions do not transfer automatically. Select your audio folders and add the widget again before removing the old app.

An in-place update with the same package name and signing certificate preserves local playlists and positions. If you last used an online queue, PPlayer returns to a local playlist. The app no longer accesses the online library and leaves files you manually cached in earlier versions untouched.

## License

PPlayer’s source code is public. Personal listening is free forever. The [PPlayer Noncommercial License](LICENSE) allows noncommercial use, study, modification and sharing. When redistributing the software, retain the copyright notice and full license and identify your changes.

**Commercial use requires prior written permission from the rights holder.** This applies to the original and modified versions, including their code and assets. It covers resale, advertising revenue, paid services, for-profit business operations and integration into commercial products. For commercial licensing, contact [peter.chen@30tech.net](mailto:peter.chen@30tech.net).

Third-party dependencies, audio and artwork remain subject to their own licenses and permissions.

## Verify the work and source fingerprint

Select the version to open **About**. The work ID stays with the project. The next line shows the first 16 hex characters of the source SHA-256. No account, device or listening data is involved.

Run these commands from a trusted checkout of the relevant version. Use only candidate files you may lawfully inspect.

    mise exec -- node tools/fingerprint.mjs
    mise exec -- node tools/compare-source.mjs /path/to/candidate > comparison.json

The first command reproduces source-fingerprint.json beside the builds. It hashes LF-normalized runtime source and XML under app/src, ports/app, ports/desktop and ports/ios, plus LICENSE and version.properties. It excludes binary assets and dependencies. Verify downloaded installers separately against their published SHA-256 and, for Android, the signing certificate.

The second command reads Kotlin, Swift and JavaScript locally. It reports exact matches after line-ending normalization and possible matches with at least 12 distinct overlapping 40-token windows. Inspect both files at the reported lines. Common patterns may match and extensive changes may go undetected. The ID and hashes can be copied. Preserve the original download, URL, date, sales evidence and relevant license before drawing conclusions about unauthorized use.

## Copyright and legal responsibility

Only import and use audio you have the right to listen to. Rights to works, performances, recordings and artwork belong to their respective owners. Obtain permission before copying, distributing, reselling or publicly playing someone else’s work. Each party is responsible for its own conduct under applicable law.

For copyright concerns, contact [peter.chen@30tech.net](mailto:peter.chen@30tech.net) with details of the material and the basis of your claim. Please omit passwords and unrelated personal information.

## Build and verify the Android app

PPlayer uses Kotlin, native Android Views and MediaPlayer. It supports Android 5.0 (API 21) and later. Both the compile and target SDK levels are 34. The project manages tool versions with mise and reads the app version from [version.properties](version.properties).

Prepare Android SDK 34, Build Tools 34.0.0 and the dependencies listed in the [offline build guide](docs/offline-build.md) (in Chinese). From the repository root, run these commands.

```bash
mise install
mise exec -- ./scripts/build-manual.sh
mise exec -- ./scripts/verify-apk.sh
```

The APK and build metadata are stored under `app/build-manual/<version>/`. The maintainer manages production signing credentials separately. Check that the package name and signing certificate match before updating. A debug APK cannot replace a production-signed installation.

Tap the version number at the bottom of the player to see the version, update date and contact details.
