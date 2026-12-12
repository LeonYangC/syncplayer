# SyncPlayer Product Requirements Document

## 1. Product Goal

SyncPlayer plays media and synchronizes connected devices with matching scripts. The Android version plays U.F.O. TW CSV scripts. The [Windows desktop version](#22-windows-desktop) can play a Funscript position track and CSV rotation tracks together, with independent Intiface Central routes.

The Android MVP lets users pick media, find a matching CSV, and preview U.F.O. TW timing before connecting hardware.

## 2. Target Users

- Users who have ASMR/audio/video media files and matching U.F.O. TW CSV scripts.
- Users who store scripts in one or more separate folders.
- Users who need to confirm script timing, strength, density, and direction before connecting real hardware.

## 3. Android MVP Scope

### In Scope

- Android app built with Kotlin and Jetpack Compose.
- Media playback using Media3 / ExoPlayer.
- Supported media types:
  - `.mp3`, `.wav`, `.mp4`, `.mkv`, `.avi`, `.mov`, `.flac`, `.aac`, `.ogg`, `.webm`, `.m4a`, `.3gp`
- **Media folder selection**: pick a media folder via `OpenDocumentTree`, scan all media files inside.
- **Collapsible left sidebar**: file-manager-like browser with folders and files mixed, icons to distinguish.
- **Subfolder navigation**: tap 📁 folder to enter, tap `←` to go back to parent.
- **Folder persistence**: last opened media folder is remembered across app restarts.
- **Sidebar navigation**: system back gesture (`BackHandler`) closes the sidebar when open.
- **Auto-advance playback**: when current media finishes, automatically plays the next file in the folder.
- CSV script loading.
- Automatic CSV matching from configured script folders **and** current media folder.
- Direction indicator (circular arrow + CW/CCW label).
- Strength bar indicator.
- Script timeline preview (1-minute lookahead + long-press full-file popup).
- **Subtitle support**:
  - SRT subtitle parsing.
  - Auto-match subtitle from media folder (same base filename).
  - Manual subtitle picker in left sidebar.
  - ExoPlayer side-loaded subtitle track via `SubtitleConfiguration`.
  - White text, black outline, transparent background, 18sp fixed size.
- **Settings screen**:
  - Script folder management (add/remove, persisted via SharedPreferences).
  - Placeholder for sync offset and poll interval.
- **TopAppBar**:
  - Player page: Material `Menu` icon (left), `SyncPlayer` title (center), Material `Refresh` icon (right).
  - Connection page: `连接` title.
  - Settings page: `设置` title.
- **UI language & theme**: all user-facing copy is Simplified Chinese, centralized in `strings.xml`; dark theme follows the system setting via `isSystemInDarkTheme()`.
- **Playback robustness**: screen stays on during playback (`keepScreenOn`); audio focus is handled (`setAudioAttributes(..., true)`) and playback pauses when audio output becomes noisy (`setHandleAudioBecomingNoisy(true)`, e.g. headphone unplug); playback state (media, subtitle, position) survives configuration changes such as rotation via `rememberSaveable`.
- Bottom navigation bar with three tabs: Play, Connect, Settings.
- Background playback: switching tabs or hiding the app does not stop playback.
- **Intiface connection (external + embedded mode via WebSocket):**
  - Connect to Intiface Central running on PC (external) or same device (embedded).
  - URL history: remembers last 3 successfully connected URLs, clickable chips below input.
  - Scan for Buttplug-compatible devices.
  - Device list with selection.
  - Send `RotateCmd` to control U.F.O. TW rotation speed and direction.
  - Auto-ping to keep connection alive (respects `ServerInfo.MaxPingTime`).
  - Connection state monitoring (Connected / Connecting / Disconnected / Error).
  - Network diagnostics tool for troubleshooting connectivity.

### Out of Scope For Current MVP

- SMB browsing and playback.
- Full settings persistence beyond script folders and URL history.
- Script editing.
- Multi-device orchestration.
- Google Play release work.
- ASS/SSA subtitle parsing (SRT and VTT are parsed natively; ExoPlayer renders all formats).

## 4. Core User Flow

1. User opens the app (lands on Player tab).
2. App automatically restores and scans the last opened media folder.
3. User taps `≡` in TopAppBar to open left sidebar (if not already open).
4. Sidebar shows mixed folders (📁) and media files (🎵) from the current directory.
5. User can tap 📁 folders to navigate into subdirectories, or `←` to go back.
6. User taps a 🎵 media file to play it.
7. App plays the media.
8. App automatically searches configured script folders **and** the **current browsed directory** (including subfolders) for matching CSV.
9. App automatically searches the **current browsed directory** for matching subtitle (same base filename).
10. App loads matching CSV and subtitle if found.
11. App previews direction, strength, and script activity in sync with playback.
12. Subtitle displays with white text, black outline, transparent background.
13. When playback ends, app automatically advances to the next file in the folder.

Manual CSV picking and manual subtitle picking are available via the "Select"/"Change" buttons next to the CSV and Subtitle info rows. The app first shows files in the current video folder; if none exist, the user can browse other folders via the system picker.

## 5. Auto Matching Rules

### CSV Auto Matching

When the user selects a media file, the app searches **both** configured script folders **and** the **current browsed directory** (which may be a subfolder of the root media folder) for a matching CSV.

For media:

```text
example.mp3
```

Valid script matches:

```text
example.csv
exampleUFO.csv
```

Rules:

- Match by base filename.
- Ignore file extension.
- Matching is case-insensitive.
- Optional `UFO` suffix is allowed before `.csv`.
- Exact same-name and same-name + `UFO` matches always take priority.
- If no exact match exists, the app may use fuzzy title matching.
- Fuzzy matching normalizes titles by removing common script suffixes/notes such as `UFO`, `UFOTW`, bracketed notes, whitespace, punctuation, and known variant labels such as `緩和`.
- Fuzzy matching succeeds only when normalized title similarity is at least `85%`.
- If multiple fuzzy candidates pass the threshold, choose the highest similarity score.
- Script folders are remembered by the app.
- User can add/remove script folders in **Settings → Script Folders**.
- **Subfolder support**: when the user navigates into a subfolder in the sidebar, auto-matching searches that subfolder for CSVs alongside the configured script folders.

### Subtitle Auto Matching

When the user selects a media file, the app searches the **current browsed directory** (which may be a subfolder) for a matching subtitle.

For media:

```text
example.mp4
```

Valid subtitle matches:

```text
example.srt
example.ass
example.ssa
example.vtt
```

Rules:

- Match by base filename.
- Ignore file extension.
- Matching is case-insensitive.
- Supported subtitle extensions: `.srt`, `.ass`, `.ssa`, `.vtt`.
- **Subfolder support**: when the user navigates into a subfolder, auto-matching searches that subfolder for subtitles.
- **No subtitle leakage**: when switching to a new media file that has no matching subtitle, the previous subtitle track is explicitly removed from the player. The player is rebuilt with a subtitle-free `MediaItem` before auto-matching begins, ensuring old subtitles never overlay onto the new file.

## 6. CSV Format Requirements

### U.F.O. CSV Format

The known single-channel U.F.O. CSV format uses three columns:

```text
time,direction,value
```

Example:

```text
3539,0,20
3657,1,40
```

Meaning:

- First column is time in `1/10 second` units.
  - `3539` means `353.9 seconds`.
  - Internally this becomes `353900 ms`.
- Second column is rotation direction.
  - `0` means counterclockwise.
  - `1` means clockwise.
- Third column is strength / speed value.
  - Expected range: `0..100`.

### Dual-Channel U.F.O. CSV Format

Some U.F.O. TW scripts use five columns and encode left/right channels separately:

```text
time,leftDirection,leftStrength,rightDirection,rightStrength
```

Example:

```text
3196,1,40,0,0
3201,0,40,1,40
3216,0,0,0,40
```

Meaning:

- First column is time in `1/10 second` units.
- Second column is left-channel rotation direction.
  - `0` means counterclockwise.
  - `1` means clockwise.
- Third column is left-channel strength / speed value.
- Fourth column is right-channel rotation direction.
  - `0` means counterclockwise.
  - `1` means clockwise.
- Fifth column is right-channel strength / speed value.
- Strength values are expected to be `0..100`.

The parser must auto-detect this format when rows have five numeric columns and columns 2 and 4 contain only `0/1` direction values. The app must preserve independent left/right direction and strength; it must not collapse five-column scripts into a single channel.

### Other Accepted CSV Forms

The parser should also tolerate:

- Headers such as `time,pos`, `timestamp,position`, `seconds,value`.
- Decimal seconds such as `1.5,80`.
- Integer milliseconds where clearly detected.
- Position values in `0..100`.
- Normalized position values in `0.0..1.0`.
- Comma, semicolon, or tab delimiters.

## 7. Player Screen UI Requirements

The Player screen uses a **Row layout** with a collapsible left sidebar and main content area.

### Left Sidebar (220 dp, `surfaceVariant` background)

- **Top row**:
  - Material `ArrowBack` icon button with Chinese `contentDescription` (shown when not at root folder) — returns to parent directory.
  - Current folder name (truncated).
  - `📁` button to pick a different root media folder.
- **File list**: scrollable mixed list of folders and media files.
  - 📁 **Folders**: tap to navigate into subdirectory.
  - 🎵 **Media files**: tap to play. Current playing file highlighted with `primaryContainer` background.
- **Bottom buttons** (borderless `TextButton` + `RectangleShape`):
  - `Pick CSV` — manual CSV selection fallback.
  - `Pick Subtitle` — manual subtitle selection fallback.
- **System back gesture**: when sidebar is open, back gesture/return key closes it (`BackHandler`).

### Main Content Area

- **Media player**: ExoPlayer `PlayerView` (230 dp height).
- **Info rows**:
  - Media filename.
  - CSV filename or status, with "Select"/"Change" button on the right.
  - Subtitle filename or status, with "Select"/"Change" button on the right.
  - Tapping Select/Change opens an `AlertDialog` listing files in the current video folder first; if the folder is empty, an inline message is shown and "Browse other folder..." opens the system picker.
- **Combined preview row** containing:
  - Script timeline preview (device-state heatmap only).
  - For dual-channel scripts, left and right channels must be visually distinguishable without moving the layout.
- Direction and strength indicators have been removed from the preview row; the timeline heatmap alone conveys device state and intensity information.

Avoid showing:

- Extra explanatory notes.
- Matching-rule copy on the main screen.
- Auto-match debug messages unless there is an error.
- Separate sync speed and direction text.
- Redundant titles above the combined preview row.
- Direction arrows or real-time strength bars in the preview row.

## 8. Settings Screen Requirements

The Settings screen contains:

- **Sync offset**: placeholder (not yet implemented).
- **Poll interval**: placeholder (not yet implemented).
- **Rotation Strength Scale**:
  - Slider from 0% to 200% in 10% steps.
  - Default value: 100%.
  - Scales the output speed sent to the device before clamping to `0.0..1.0`.
  - 100% = normal script values; 200% = double strength (capped at max).
  - Dragging updates only a local pending value; the scale is applied to the shared state and persisted once on drag release (`onValueChangeFinished`), avoiding repeated engine resets and SharedPreferences writes during a drag.
  - Persisted via SharedPreferences (`strength_scale` key in `player_prefs`).
- **Script Folders (Auto-match)**:
  - List of configured script folders with Remove buttons.
  - `Add Script Folder` button to pick a new folder via `OpenDocumentTree`.
  - Folders persisted via SharedPreferences.
  - Used for automatic CSV matching when a media file is selected.

## 9. Direction Indicator Requirements (Removed)

The direction indicator and real-time strength bar have been removed from the Player preview row. User feedback indicated that rotation direction and instantaneous strength were not useful during playback; the script timeline heatmap alone provides sufficient state and intensity information.

The `DirectionIndicator` and `StrengthBar` composables have been removed from `MotionPreview`. The timeline preview now occupies the full width of the preview row for both single-channel and dual-channel scripts.

## 10. Script Preview Timeline Requirements

The script preview should look like a compact timeline strip.

Requirements:

- One timeline lane.
- Timeline displays a one-minute lookahead window from the current playback position.
- Red playhead is aligned to the left edge of that lookahead window.
- For dual-channel scripts, show two aligned lanes:
  - upper lane = left channel.
  - lower lane = right channel.
- Long-pressing the script preview timeline shows a popup overlay with the full-file preview.
  - Popup appears while the finger is held down.
  - Popup disappears on release.
  - In the popup, the red playhead moves within the entire script/media timeline.
- Interval color indicates approximate strength using a **6-stepped color band** (not a linear gradient):
  - **0–18%**: light cyan `#BFE7F3`
  - **18–36%**: medium blue `#73B9CF`
  - **36–54%**: yellow `#EED45C`
  - **54–72%**: orange `#FFAE45`
  - **72–90%**: deep orange `#FF7A2F`
  - **90–100%**: red `#FF2D1F`
- Interval alpha is uniform (opaque); colors are solid, not translucent.
- A zero-strength/stopped interval is transparent (uses the default Canvas / popup background).
- Interval height indicates approximate strength (minimum 18% height so even low values remain visible).
- **1-minute preview bars** have a dark outline border (1dp stroke, `outline` color) for crisp visual separation.
- **Popup full-file preview bars** have no border (cleaner dense view) and only use the fill color.
- Timeline should be visually similar to a media editor/event strip.

## 11. Subtitle Display Requirements

Subtitle is rendered by ExoPlayer's internal `SubtitleView`.

Style:

- **Font color**: white (`#FFFFFF`).
- **Background**: transparent (no background box).
- **Outline**: black outline (`EDGE_TYPE_OUTLINE`).
- **Font size**: 18sp (fixed, ignores embedded font sizes).
- **Embedded styles**: ignored (`setApplyEmbeddedStyles(false)`).

Implementation:

- Subtitle file loaded as side-loaded track via `MediaItem.SubtitleConfiguration`.
- MIME type auto-detected from extension: `.ass`/`.ssa` → `TEXT_SSA`, `.vtt` → `TEXT_VTT`, default → `APPLICATION_SUBRIP`.
- VTT files are normalized before being handed to ExoPlayer: the app writes a cache copy with `WEBVTT` uppercase signature, UTF-8 text, and normalized LF line endings. This lets non-standard files such as `WebVTT` render while keeping the source file unchanged.
- Language set to `und` (undefined).
- Selection flags set to `SELECTION_FLAG_DEFAULT`.
- **Media switch handling**: when a new media file is selected, the player is first rebuilt with a subtitle-free `MediaItem`. Only if auto-matching finds a subtitle for the new file is the player rebuilt again with the subtitle track. This prevents the previous file's subtitles from persisting onto a new file that has no matching subtitle.
- **Subtitle selection preserves playback position**: all `setMediaItem` calls that rebuild the media item with a new subtitle track pass `resetPosition = false`, so the video does not jump back to the beginning when the user changes subtitles.

## 12. TopAppBar Requirements

The app uses a `CenterAlignedTopAppBar` with dynamic content per page.

| Page | Navigation Icon (Left) | Title (Center) | Actions (Right) |
|------|------------------------|----------------|-------------------|
| Player | Material `Menu` icon (sidebar toggle) | `SyncPlayer` | Material `Refresh` icon (re-run CSV match) |
| Connection | (none) | `连接` | (none) |
| Settings | (none) | `设置` | (none) |

Behavior:

- Menu icon toggles the left sidebar open/close; both top-bar icons expose Chinese `contentDescription` for accessibility.
- Refresh icon re-runs CSV auto-match for the current media file (enabled only when media is selected).
- Title changes immediately when switching tabs.

## 13. Bottom Navigation Requirements

The app uses a bottom navigation bar with three tabs.

Tabs:

| Tab | Label | Icon | Content |
|-----|-------|------|---------|
| 1 | 播放 | Play triangle (Canvas) | Player screen with media, sidebar, and preview |
| 2 | 连接 | Two dots with line (Canvas, color changes by state) | Intiface connection, scan, device list |
| 3 | 设置 | Gear (Canvas) | Settings: script folders, sync offset, poll interval |

Behavior:

- Tapping a tab switches the visible page.
- The currently selected tab is highlighted with the primary theme color.
- Unselected tabs use the on-surface-variant color.
- All three pages remain alive in the composition (page stacking) so that playback is not interrupted when switching tabs.
- **Connect tab icon state**:
  - **Connected**: solid line + larger dots, green (`#4CAF50`).
  - **Connecting**: dashed line + dots, amber (`#FFA000`).
  - **Error**: X mark, red (`#E53935`).
  - **Disconnected**: default style, follows theme color.

## 14. Background Playback Requirements

Playback must not stop when:

- The user switches from the Play tab to the Connect or Settings tab.
- The user presses the Home button and hides the app.
- The user opens another app (the app is no longer in the foreground).

Implementation approach:

- All three main pages (Play, Connect, Settings) remain in the Compose tree at all times.
- Visibility is controlled by `alpha` and `zIndex`, not by adding/removing composables.
- ExoPlayer and `MediaSession` are owned by `PlaybackService`, a `MediaSessionService` declared as a `mediaPlayback` foreground service.
- The player page connects through a Media3 `MediaController`; destroying or recreating the Activity does not release the service-owned player.
- The media foreground-service notification exposes system playback state and keeps playback eligible to continue while the app is backgrounded.
- `SyncEngine` polling runs in `PlaybackService` every 50ms and uses the application-scoped `IntifaceDeviceRepository`, so device output follows background playback.
- The app requests notification permission on Android 13+ and declares `FOREGROUND_SERVICE` plus `FOREGROUND_SERVICE_MEDIA_PLAYBACK`.
- Pressing Home or opening another app keeps playback running. Explicitly removing SyncPlayer from the recent-apps screen is treated as **Close**: playback stops, the floating subtitle is removed, a device stop command is sent, media items are cleared, and `PlaybackService` terminates.

### Floating subtitle overlay

- Settings contains a floating-subtitle section with enable/disable, touch-through, font-size (14-48sp), and background-opacity (0-100%) controls.
- Enabling the feature checks `Settings.canDrawOverlays()` and opens `ACTION_MANAGE_OVERLAY_PERMISSION` when system approval is missing.
- The overlay uses `TYPE_APPLICATION_OVERLAY`, white outlined text, a configurable rounded black background, and persists its dragged screen position.
- With touch-through disabled, the user can drag the subtitle window. With touch-through enabled, the window uses `FLAG_NOT_TOUCHABLE` so input reaches the app below it.
- The service selects cues using the service-owned player's current position; cue start is inclusive and cue end is exclusive. Overlapping cues are joined with line breaks.
- Floating rendering supports the app's natively parsed SRT and VTT tracks. ASS/SSA continue to render inside Media3's `SubtitleView` but are not shown in the floating window until native ASS/SSA parsing is added.
- The overlay is removed when disabled, when permission is unavailable, or when `PlaybackService` is destroyed.

## 15. Auto-Advance Playback Requirements

When the current media file finishes playing:

- App detects `Player.STATE_ENDED`.
- App finds the current file's index in the folder's file list.
- If there is a next file, app automatically calls `playMediaFile()` for it.
- Auto-advance triggers only once per playback end (guarded by a flag).
- Manual file selection resets the auto-advance flag.
- CSV and subtitle auto-matching run normally for the next file.

## 16. Data Model Requirements

### ScriptAction

- `atMs`: action timestamp in milliseconds.
- `position`: left/default strength/speed value from `0..100`.
- `clockwise`: optional left/default rotation direction.
- `rightPosition`: optional right-channel strength/speed value from `0..100`.
- `rightClockwise`: optional right-channel rotation direction.

Direction semantics:

- `clockwise = true`: clockwise.
- `clockwise = false`: counterclockwise.
- `clockwise = null`: direction not provided by script.
- `rightPosition/rightClockwise = null`: script is single-channel, or right channel is not provided.

### SubtitleCue

- `startMs`: cue start timestamp in milliseconds.
- `endMs`: cue end timestamp in milliseconds.
- `text`: cue text content.

### SubtitleTrack

- `name`: subtitle filename.
- `cues`: list of `SubtitleCue`.

## 17. Sync Behavior Requirements

`SyncEngine` converts playback time into device command state.

Rules:

- Use current playback position in milliseconds.
- Apply optional offset later when settings are implemented.
- Find latest applicable script action.
- Speed is `position / 100`.
- Apply **Rotation Strength Scale** (default 100%, range 0-200%):
  - `scaledSpeed = (speed * strengthScale / 100).coerceIn(0.0, 1.0)`.
  - Scale is passed into `SyncEngine` at creation time from `SyncPlayerApp` shared state.
  - 200% allows boosting low-intensity scripts, but values are clamped to `1.0` (device max).
- If `clockwise` exists in the script action, use it directly.
- If `clockwise` is missing, infer direction from position changes.
- For single-channel scripts, send the same output to all supported rotation features.
- For dual-channel scripts, send left and right outputs independently.
- Only send rotation indexes reported by the selected device's `RotateCmd.FeatureCount` or `ScalarCmd.FeatureCount`.
- If the selected device reports one rotation feature, use the left/default channel.
- If the selected device reports two or more rotation features, map index `0` to left and index `1` to right.
- If a U.F.O/U.F.O TW-like device is driven by a dual-channel script, send left and right channel commands separately with a short delay instead of bundling both rotations into one command.
- Clamp all outgoing speeds to `0.0..1.0`.
- For first real-machine tests, support a temporary max-speed safety limit.
- On pause or stop, stop preview/device output.
  - **Stop deduplication**: `SyncEngine` tracks `hasSentStop` to avoid sending `StopDeviceCmd` repeatedly when the script is before the first action or after the last action.
  - The playback polling loop tracks `wasPlaying` and only calls `deviceRepository.stop()` once when transitioning from playing to not playing.
- On seek backwards, reset sync pointer.
- **Strength scale shared state**: `strengthScale` lives in `SyncPlayerApp` and is passed to both `PlayerScreen` (for `SyncEngine`) and `SettingsScreen` (for the slider). `SyncEngine.strengthScale` is a mutable property updated at runtime from the shared state, so slider changes take effect without rebuilding the engine or resetting its sync pointer.
- **Slider rounding**: The Settings slider rounds to the nearest 10% using `((it / 10).roundToInt() * 10).coerceIn(0, 200)`. The new scale is applied and persisted only on drag release (`onValueChangeFinished`).

## 18. Intiface Connection Requirements

### Connection Modes

Two modes are supported:

1. **External Intiface**: Connect to Intiface Central running on another device (PC, etc.).
   - Default URL: `ws://192.168.1.100:12345`.
   - URL history remembers last 3 successfully connected URLs.
   - History chips displayed below URL input for quick selection.
2. **Embedded Intiface**: Connect to Intiface Central running on the same Android device.
   - Default URL: `ws://127.0.0.1:12345`.
   - Requires installing Intiface Central from Google Play.

### URL History

- Stored in separate SharedPreferences (`device_prefs`).
- Maximum 3 entries.
- New successful connection adds URL to top of history.
- Duplicate URLs are deduplicated (moved to top).
- History is only saved for External mode connections.

### Protocol Details

- Uses Buttplug protocol v2 (MessageVersion = 2) for maximum compatibility.
- JSON message format: `[{"TypeName":{"Id":N,...}}]` (type as object key, not `Type` field).
- All `Id` fields use PascalCase `Id` (not lowercase `id`).
- Handshake sequence: `RequestServerInfo` → `ServerInfo` → `RequestDeviceList`.
- Ping interval derived from `ServerInfo.MaxPingTime` (typically `MaxPingTime / 3`, minimum 200ms).
- **Ping response detection**: the ping loop sends `Ping` and awaits `Ok` response. If two consecutive pings time out, the connection is considered dead and `disconnectInternal()` is called automatically. This prevents the UI from showing "Connected" after the app is killed in the background and the WebSocket silently dies.
- WebSocket library auto-ping disabled (`connectionLostTimeout = 0`) to avoid conflict with Buttplug Ping.
- Device capability tracking must read both `DeviceMessages.RotateCmd.FeatureCount` and `DeviceMessages.ScalarCmd.FeatureCount` from `DeviceList` and `DeviceAdded`.
- Prefer `RotateCmd` when the selected device reports it. If a device reports scalar rotation capability but no `RotateCmd`, send `ScalarCmd` entries with `ActuatorType = "Rotate"`.
- For dual-channel scripts, send independent left/right `RotateCmd` or `ScalarCmd` subcommands when the selected device exposes at least two rotate features.
- Never send a rotate subcommand for an index greater than or equal to the selected device's rotate feature count.
- Send `StopDeviceCmd` before deselecting, disconnecting, reconnecting, or closing the WebSocket when a device is selected.
- **Command timeouts**: `RotateCmd` and `StopDeviceCmd` both use a 1000ms response timeout (reduced from 5000ms to prevent the sync loop from stalling).
- **Stop deduplication**: `IntifaceDeviceRepository.stop()` tracks `lastStopDeviceIndex` to skip redundant `StopDeviceCmd` sends for the same device.
- **Pending cleanup**: `sendAndAwait` uses `try-finally` to remove timed-out entries from the `pending` map, preventing memory leaks.

### Connection State UI Synchronization

- `DeviceScreen` uses `collectAsState()` to read `connectionState` directly from `IntifaceDeviceRepository` as the single source of truth.
- `SyncPlayerApp` also collects the same flow to drive the bottom navigation bar "Connect" icon color.
- This eliminates race conditions between manual state updates and flow emissions.

### Known Issues

- Android 9+ requires `android:usesCleartextTraffic="true"` for `ws://` (non-TLS) connections.
- Android emulator uses `10.0.2.2` to reach host machine (not host's LAN IP).
- Intiface Central must bind to `0.0.0.0` (not `127.0.0.1`) to accept external connections.

## 19. Verification Requirements

Every implementation change should pass:

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
```

Existing tests should cover:

- U.F.O. three-column CSV parsing.
- U.F.O. five-column dual-channel CSV parsing.
- `1/10 second` timestamp conversion.
- Direction-column decoding.
- Left/right direction and strength preservation.
- Decimal-second CSV parsing.
- Auto matching exact same-name CSV.
- Auto matching optional `UFO` suffix CSV.
- Rotate command generation respects device rotate feature count.
- Stop command is sent before disconnect/deselect flows when a device is selected.
- **SyncEngine strength scaling**:
  - 50% scale halves speed.
  - 200% scale doubles and clamps to 1.0.
  - Dual-channel left and right scaled independently.
  - Scale change causes re-send on next update.
  - 0% scale sends zero speed.
  - No re-send when scaled value is unchanged.
  - Stop is sent when playback ends.
- **Build verification**: every change must pass `assembleDebug` and `testDebugUnitTest`.

## 20. Future Product Scope

1. Add sync offset settings (UI placeholder exists, logic pending).
2. Add poll interval settings (UI placeholder exists, logic pending).
3. Add SMB browsing.
4. Add SMB media playback.
5. Add SMB script auto matching using the same filename rules.
6. Implement true embedded Intiface mode (direct BLE, no Intiface Central required).
7. Add robust error and connection state handling.
8. Add device renaming / favorites.
9. Add ASS/SSA native subtitle parsing (currently SRT and VTT are parsed natively; ExoPlayer renders all formats).
10. Add subtitle style customization in Settings (font size, color, outline).
11. Add playback progress persistence (remember position per file).
12. Add shuffle/repeat playback modes.

## 21. Development Pause — Current Status

**Development is paused at this point.** The following summarizes the state of the codebase as of the last commit.

> 2026-07-21 update: a correctness-fix and UI-polish round landed after the pause (race fixes, playback robustness, Chinese UI unification). New entries are appended to the tables below.

### Completed Features

| Feature | Status | Notes |
|---------|--------|-------|
| Media playback (ExoPlayer) | ✅ Done | Supports all listed formats |
| Media folder selection + sidebar | ✅ Done | `OpenDocumentTree`, collapsible sidebar, back gesture to close |
| **File browser navigation** | ✅ Done | Mixed 📁 folders + 🎵 files, enter/exit subfolders, `←` back button |
| **Media folder persistence** | ✅ Done | Last opened folder restored on app launch |
| CSV auto-matching | ✅ Done | Searches both configured script folders and current media folder |
| CSV manual picker | ✅ Done | In sidebar, MIME-filtered |
| Script timeline preview | ✅ Done | 1-min lookahead + long-press full popup |
| Subtitle auto/manual match | ✅ Done | SRT/VTT parsing, side-loaded track, white text / black outline |
| Background playback | ✅ Done | ExoPlayer/MediaSession/SyncEngine hosted by foreground `MediaSessionService`; UI controls through `MediaController` |
| Floating subtitle overlay | ✅ Done | SRT/VTT cue overlay above other apps; permission flow, drag position, touch-through, font size and background opacity |
| Bottom navigation | ✅ Done | Play / Connect / Settings with Canvas icons |
| Dynamic TopAppBar | ✅ Done | `SyncPlayer` / `Connection` / `Settings` titles, `≡` + `↻` on Player |
| Intiface External mode | ✅ Done | WebSocket, Buttplug v2, ping, device scan, `RotateCmd` |
| Intiface Embedded mode | ✅ Done | Connects to local Intiface Central on same device |
| URL history | ✅ Done | Last 3 successful External URLs, clickable chips |
| Auto-advance playback | ✅ Done | Plays next file on `STATE_ENDED` |
| Settings — Script folders | ✅ Done | Add/remove, persisted via SharedPreferences |
| Dual-channel U.F.O. CSV | ✅ Done | 5-column `time,leftDir,leftStr,rightDir,rightStr` auto-detected; left/right preserved independently |
| Dual-channel preview UI | ✅ Done | Stacked L/R rows with timeline heatmap per channel |
| Dual-channel Intiface output | ✅ Done | `RotateCmd` sends index 0=left, index 1=right when device has ≥2 rotate features |
| Bottom nav icons | ✅ Done | Canvas icons at 28 dp |
| **Rotation Strength Scale** | ✅ Done | Settings slider 0-200%, persisted via SharedPreferences, applied in `SyncEngine` before clamping to `0..1` |
| **Strength scale shared state** | ✅ Done | `strengthScale` lifted to `SyncPlayerApp`, passed to `PlayerScreen` and `SettingsScreen`; `remember(script, strengthScale)` rebuilds `SyncEngine` instantly |
| **Slider 10% rounding** | ✅ Done | `((it / 10).roundToInt() * 10).coerceIn(0, 200)` |
| VTT subtitle parsing | ✅ Done | Native WebVTT parser with `WEBVTT` header skip, `NOTE`/`STYLE`/`REGION` block skip |
| VTT playback normalization | ✅ Done | Non-standard VTT headers such as `WebVTT` are normalized to a cached `WEBVTT` file before side-loading into ExoPlayer |
| VTT case-insensitive header | ✅ Done | Parser detects `WebVTT`/`WEBVTT`/any case variant via `startsWith(..., ignoreCase = true)` |
| Subtitle picker MIME filter | ✅ Done | `*/*` to allow `.mp3.vtt` and other compound-extension files |
| Command-level error isolation | ✅ Done | Pending-response `ErrorMsg` no longer triggers global `ConnectionState.Error` |
| Device capability filtering | ✅ Done | Devices with `rotateFeatureCount == 0` are shown disabled (`No rotation` label, 50% alpha, non-clickable) |
| **Connection state UI sync** | ✅ Done | `DeviceScreen` uses `collectAsState()` from `IntifaceDeviceRepository.connectionState` as single source of truth |
| **Bottom nav connection icon state** | ✅ Done | Icon color/shape changes by connection state: green (connected), amber (connecting), red (error), theme (disconnected) |
| **Ping response detection** | ✅ Done | Ping loop awaits `Ok` response; 2 consecutive timeouts trigger automatic `disconnectInternal()` |
| **Stop deduplication** | ✅ Done | `SyncEngine.hasSentStop` + `IntifaceDeviceRepository.lastStopDeviceIndex` prevent redundant `StopDeviceCmd` |
| **Command timeout reduction** | ✅ Done | `RotateCmd` and `StopDeviceCmd` timeout reduced from 5000ms to 1000ms |
| **Preview simplification** | ✅ Done | `DirectionIndicator` and `StrengthBar` removed from `MotionPreview`; only `ScriptTimelinePreview` (strength heatmap) remains |
| **Script timeline color scheme** | ✅ Done | Strength heatmap uses **6-stepped palette**: light cyan → blue → yellow → orange → deep orange → red; transparent (default) background instead of white; 1-min preview bars have border, popup bars have no border |
| **Folder cover images** | ✅ Done | Sidebar folders display enlarged items (48dp cover + `bodyMedium` text); first jpg/png in each folder shown as cover via `FolderCoverImage` composable |
| **CSV/Subtitle picker relocation** | ✅ Done | Manual pickers moved from sidebar bottom to main content `InfoRow` with "Select"/"Change" button on the right of CSV/Subtitle status lines |
| **Current-folder prioritized selection** | ✅ Done | Clicking Select/Change opens `AlertDialog` listing CSV/subtitle files in current video folder first; empty current-folder lists show an inline message, and "Browse other folder..." opens the system `OpenDocument` picker |
| **Subtitle selection preserves playback position** | ✅ Done | All `setMediaItem` calls pass `resetPosition = false` so switching subtitles does not restart the video |
| **Dialog filename horizontal scroll** | ✅ Done | Long CSV/subtitle filenames in picker dialogs are left-aligned and horizontally scrollable via `horizontalScroll(rememberScrollState())` |
| **UI 中文化** | ✅ Done | All user-facing copy unified to Simplified Chinese and centralized in `strings.xml` |
| **深色模式跟随系统** | ✅ Done | `SyncPlayerTheme` defaults to `isSystemInDarkTheme()` |
| **顶部栏 Material 图标** | ✅ Done | `Menu`/`Refresh`/`ArrowBack` icons with Chinese `contentDescription`, replacing `≡`/`↻`/`←` text glyphs |
| **播放常亮与音频焦点** | ✅ Done | PlayerView `keepScreenOn = true`; `setAudioAttributes(DEFAULT, true)`; `setHandleAudioBecomingNoisy(true)` |
| **旋转恢复播放状态** | ✅ Done | Media/subtitle/position survive configuration changes via `rememberSaveable`; player re-prepares, seeks to saved position, and re-runs CSV auto-match |
| **Strength scale 应用时机** | ✅ Done | Drag updates local pending value only; applied and persisted on release; `SyncEngine.strengthScale` is a runtime-mutable property (no engine rebuild) |

### Known Bugs (Fixed)

| Bug | Fix |
|-----|-----|
| CSV name not cleared on file switch when no match found | `csvName = null` added to `onFailure` branch |
| Subfolder navigation crash (second folder caused app to exit) | `listFolderContents` now correctly uses root tree URI + subfolder document ID for `buildChildDocumentsUriUsingTree` |
| Settings script folder changes not reflected in Player auto-match | `PlayerScreen` no longer caches `scriptFolders` in `remember`; always reads latest from SharedPreferences via `loadScriptFolders(context)` |
| Old subtitle persists when switching to media with no subtitle match | `playMediaFile()` now starts playback with a subtitle-free `MediaItem`, then rebuilds with subtitle only on successful auto-match; failure branch explicitly rebuilds without subtitle |
| Auto-match CSV/subtitle fails in subfolders | `autoLoadMatchingScript` and `autoLoadMatchingSubtitle` now use `browseUri` (current directory) instead of root `mediaFolderUri`; `listCsvDocumentsInFolder` and `listSubtitleDocumentsInFolder` now share `resolveFolderUri()` to correctly handle document URIs |
| **Connection state out of sync after app background kill** | `DeviceScreen` now uses `collectAsState()` from repository flow; `SyncPlayerApp` also collects the same flow for bottom nav icon; ping loop detects dead connections via response timeout |
| **VTT subtitle not displaying (`WebVTT` vs `WEBVTT`)** | `VttSubtitleParser` now uses `startsWith("WEBVTT", ignoreCase = true)` so `WebVTT`/`webvtt`/any case variant is correctly recognized and parsed |
| **StopDeviceCmd sent 20×/second during pause** | Playback loop tracks `wasPlaying` and only calls `stop()` once on play→pause transition; `SyncEngine` tracks `hasSentStop` for before-first-action and after-last-action states |
| **RotateCmd/StopDeviceCmd 5s timeout stalls sync loop** | Timeout reduced to 1000ms for both commands |
| **Pending map memory leak on timeout** | `sendAndAwait` now uses `try-finally` to remove timed-out entries from `pending` map |
| **快速切换媒体时自动匹配结果互相覆盖** | 播放与刷新路径统一经过可取消的 `autoMatchJob`，切换文件或触发刷新时先取消旧任务，旧结果不再覆盖新状态 |
| **拖动强度滑块反复重建 SyncEngine 并高频写 SharedPreferences** | 拖动期间仅更新本地 pending 值，松手才应用并持久化；`SyncEngine.strengthScale` 改为可变属性，运行时直接更新 |
| **CSV 在部分 ROM 上无法选择**（MIME 识别为 `application/vnd.ms-excel`/`application/octet-stream`） | CSV picker MIME 数组扩展为 5 项（含上述两种） |
| **`takePersistableUriPermission` 抛 `SecurityException`** | 两处调用均以 `runCatching` 包裹 |
| **空 CSV（无动作）导致 `buildScriptStatus` 崩溃** | 改用 `firstOrNull` 并返回“CSV 已加载，但没有任何动作。” |
| **播放时屏幕自动休眠、拔耳机后继续外放** | PlayerView `keepScreenOn = true`；`setAudioAttributes(..., true)` + `setHandleAudioBecomingNoisy(true)` |
| **旋转屏幕丢失播放状态** | 关键状态改用 `rememberSaveable`，配置变更后恢复媒体、字幕与播放进度 |
| **连接状态用显示字符串比较，脆弱易错** | `DeviceScreen` 改用 `ConnectionState` enum 直接比较（新增 `isConnected`） |

### Remaining Work (Deferred)

All items in **§20 Future Product Scope** remain unimplemented. The most impactful deferred items are:

1. **Sync offset** — UI placeholder only, no logic in `SyncEngine`.
2. **Poll interval** — UI placeholder only.
3. **SMB browsing/playback** — Screens exist but have no logic.
4. **True embedded Intiface** — Currently relies on separate Intiface Central app; direct BLE not implemented.
5. **ASS/SSA subtitle parsing** — ExoPlayer renders them but app has no native parser.
6. **Playback progress persistence** — Position not remembered per file.

### Build Verification

Last successful build:
```
BUILD SUCCESSFUL
```
Verified with `assembleDebug` and `testDebugUnitTest`.

## 22. Windows Desktop

### Application and playback

- Windows 10/11 x64 desktop application built with WinForms, .NET Framework 4.8 and 64-bit LibVLC 3. The Chinese interface puts the collapsible media library on the left, playback, attachments and preview in the center, and Intiface Central on the right.
- The Windows interface uses a macOS-inspired dark palette, rounded cards and controls, with consistent styling for the playback and volume sliders.
- Vertically centered chevrons on the left and right edges of the player show or hide the media library and Intiface sidebar independently. The chevrons stay visible when the sidebar is collapsed, and the player expands into the freed space. Sidebar visibility is remembered between runs, and hiding a sidebar preserves playback, device connections and routes.
- The library remembers the last media folder, browses subfolders with cover images, and opens files by double-click, file picker or drag-and-drop. It supports the media extensions in §3 from local or Windows-mounted folders. Playback continues when minimized or while settings are open. Auto-advance follows the playing file's folder order and is configurable.
- Returning to a recently visited library folder restores its cached list, selection and scroll position immediately, then checks the directory for changes in the background. Folder covers load as rows become visible and preserve the original aspect ratio. The Refresh button also clears the cover cache.
- Media controls include play/pause, 10-second rewind and fast-forward, stop and volume. Clicking the progress bar seeks directly to the chosen timestamp. Dragging previews the target time and seeks on release. The progress bar draws its background, track and thumb together in one buffered update during seeks. The thumb uses the player accent with a light outline while focused or dragged. Windows high-contrast mode uses the system control colors. Playback keeps the display awake and pauses if the default Windows audio output changes. Settings persist media and script folders, the three latest successful WebSocket addresses, rotation scale, sync offset, poll interval, volume, auto-advance and floating subtitle settings.
- Media switches and shutdown serialize LibVLC operations on a background thread, so the window can continue processing input during a switch and hide immediately on exit. Shutdown stops active device outputs and releases playback resources before the process exits. Playback, attachment and timeline button rows size to their labels.
- SRT, VTT, ASS and SSA subtitles auto-match in the media directory, with manual selection and clearing. For audio-only playback, the main player shows the current cue directly, with ASS/SSA displayed as plain text. Audio subtitle changes apply without interrupting playback. Video uses LibVLC's subtitle renderer and keeps the media timestamp and play/pause state when changing subtitles. Optional floating SRT and VTT subtitles stay above other windows with a draggable position, click-through, font size and background opacity.

### Scripts and timeline

- The player independently loads one `.funscript` and one `.csv` for the same media. Each can be selected or cleared independently. Drop the media and its companion files together to override matching.
- Both formats are searched in the media directory and configured script folders. Funscript matches the media stem or full filename before `.funscript`. CSV matching is case-insensitive, favors exact media stem and then an optional `UFO` suffix, and uses the Android 85% normalized-title fallback. Equal matches favor the media directory. Subtitle matching accepts the media stem or full filename before its subtitle extension.
- Funscript `actions` contain millisecond `at` and positions `pos` in 0–100. The player applies `inverted` when enabled and scales positions around the midpoint when an explicit `range` is present. It interpolates between positions. The Windows version reads the primary `actions` track.
- The CSV reader accepts the three- and five-column U.F.O. formats in §6, including silent or very low-strength channels, plus generic timestamp/value CSV, comma, semicolon and tab delimiters, and 0–1 normalized generic values. Five-column CSV keeps left and right independent. Three-column CSV uses the left/default route and mirrors to the right when it also has a route. The last CSV action is eligible for 100 ms after its timestamp, then the channel receives zero.
- The inline timeline shows the full media and script range with a playhead and the current script time. The compressed Funscript curve preserves short position peaks. Each rotation lane uses color for strength and retains separate clockwise and counterclockwise peaks in its upper and lower halves, including when both fall into the same visual column.
- Hover over the plotted portion of the timeline to display a magnified view of the nearest 30 seconds, clamped to the available range. The floating preview follows the pointer and shows its timestamp. It closes on mouse leave or when the player loses focus. Clicking the inline timeline still seeks directly from the player.

### Intiface Central routing

- Connect to a local or remote `ws://` or `wss://` Intiface Central server. The default is `ws://127.0.0.1:12345`. The app supports scanning, device capability discovery, connection diagnostics and Buttplug heartbeat. It negotiates Buttplug V4, then tries V3 and V2 if the server rejects the handshake.
- Funscript maps to an advertised timed or immediate position feature using V4 `OutputCmd`, or to a legacy `LinearCmd` channel. CSV maps to advertised rotation channels using V4 `Rotate` or legacy `RotateCmd`. Legacy scalar rotation uses strength only when the server exposes that capability without `RotateCmd`. V4 channels that only advertise one direction receive zero for a reverse instruction.
- The user selects one device feature per track. Position and rotation routes can target different devices or distinct features of one device. Auto-assign uses compatible channels and gives the selected device priority. Routes are valid for the current connection and output starts after the user selects **启用输出**.
- The Funscript and CSV rows each have a pause/resume button. Pausing Funscript suspends its position output. Pausing CSV suspends both rotation lanes. Media and the other script continue, and resuming uses the current effective playback time. The two pause states last for the app session. With a shared legacy device, an already-issued position segment can finish before the device is idle.
- All tracks share the media playback clock and sync offset. CSV rotation strength has an independent 0–200% setting. Pause, seek, media and script changes, route changes, playback end and disconnect send stop commands for active outputs. On seek or resume, tracks recalculate from the new effective timestamp. Timed position movements respect the device's advertised duration range and normally cap individual segments at 500 ms.

### Build and run

The root `package.ps1` builds and tests Android and Windows together. It writes the debug-signed Android APK, the Windows x64 portable ZIP with VLC, and a SHA-256 manifest in `build/dist`. GitHub Releases hold the distributable files for each published source tag.

1. Run `powershell -ExecutionPolicy Bypass -File .\windows\build.ps1` from the repository root to produce `build/windows/SyncPlayer.exe`. Add `-Test` to exercise parsing, scheduling, subtitles, loopback Buttplug V2/V3/V4 and the desktop playback flow when VLC is available.
2. Open `SyncPlayer.exe`. The Windows x64 portable package includes VLC 3 in the adjacent `vlc` directory. A local build can use that layout or an installed 64-bit VLC 3.
3. Start the Intiface Central server. In SyncPlayer, connect, scan, assign the Funscript position and CSV rotation channels, then enable output. Choose a media file to auto-match both scripts or load them with the separate selectors.
