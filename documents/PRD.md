# SyncPlayer Product Requirements Document

## 1. Product Goal

SyncPlayer is an Android app for playing local or network media while synchronizing U.F.O. TW rotation behavior from matching CSV scripts.

The near-term product goal is to make the playback + CSV sync experience understandable before implementing full SMB and Intiface control. Users should be able to pick media, have the app find the matching script, preview how the U.F.O. TW would move, and verify timing visually.

## 2. Target Users

- Users who have ASMR/audio/video media files and matching U.F.O. TW CSV scripts.
- Users who store scripts in one or more separate folders.
- Users who need to confirm script timing, strength, density, and direction before connecting real hardware.

## 3. Current MVP Scope

### In Scope

- Android app built with Kotlin and Jetpack Compose.
- Media playback using Media3 / ExoPlayer.
- Supported media types:
  - `.mp3`
  - `.wav`
  - `.mp4`
- CSV script loading.
- Automatic CSV matching from configured script folders.
- Direction indicator (circular arrow + CW/CCW label).
- Strength bar indicator.
- Script timeline preview (1-minute lookahead + long-press full-file popup).
- Folder management submenu.
- Parser support for U.F.O. CSV format.
- Bottom navigation bar with three tabs: Play, Connect, Settings.
- Background playback: switching tabs or hiding the app does not stop playback.
- **Intiface connection (external mode via WebSocket):**
  - Connect to Intiface Central running on PC or another device.
  - Scan for Buttplug-compatible devices.
  - Device list with selection.
  - Send `RotateCmd` to control U.F.O. TW rotation speed and direction.
  - Auto-ping to keep connection alive (respects `ServerInfo.MaxPingTime`).
  - Connection state monitoring (Connected / Connecting / Disconnected / Error).
  - Network diagnostics tool for troubleshooting connectivity.

### Out of Scope For Current MVP

- SMB browsing and playback.
- Embedded Intiface mode (direct BLE connection without Intiface Central).
- Full settings persistence beyond script folders.
- Script editing.
- Multi-device orchestration.
- Google Play release work.

## 4. Core User Flow

1. User opens the app (lands on Player tab).
2. User taps `Folders`.
3. User enters the folder-management submenu.
4. User taps `Add` in the top-right corner.
5. User selects one or more folders that contain CSV scripts.
6. User returns to the Player screen.
7. User taps `Pick Media`.
8. User selects `.mp3`, `.wav`, or `.mp4`.
9. App automatically searches configured script folders.
10. App loads a matching CSV if found.
11. App plays the media.
12. App previews direction, strength, and script activity in sync with playback.

Manual CSV picking remains available as a fallback.

## 5. Auto Matching Rules

When the user picks a media file, the app searches all configured script folders for a matching CSV.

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
- Supported media extensions are `.mp3`, `.wav`, and `.mp4`.
- Script folders are remembered by the app.
- User can remove script folders from the folder submenu.

## 6. CSV Format Requirements

### U.F.O. CSV Format

The known U.F.O. CSV format uses three columns:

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

### Other Accepted CSV Forms

The parser should also tolerate:

- Headers such as `time,pos`, `timestamp,position`, `seconds,value`.
- Decimal seconds such as `1.5,80`.
- Integer milliseconds where clearly detected.
- Position values in `0..100`.
- Normalized position values in `0.0..1.0`.
- Comma, semicolon, or tab delimiters.

## 7. Player Screen UI Requirements

The Player screen should stay minimal and focused.

Show only:

- Media controls / Media3 player.
- Primary actions:
  - `Pick Media`
  - `Pick CSV`
  - `Folders`
- Media filename.
- CSV filename or CSV status.
- Combined preview row containing:
  - Direction indicator (circular arrow + CW/CCW text).
  - Strength bar.
  - Script timeline preview.

Avoid showing:

- Extra explanatory notes.
- Matching-rule copy on the main screen.
- Auto-match debug messages unless there is an error.
- Separate sync speed and direction text.
- Redundant titles above the combined preview row.

## 8. Folder Submenu Requirements

The Player screen has a `Folders` button.

When clicked:

- App enters a folder-management submenu.
- Existing configured script folders are listed.
- Top-left button: `Back`.
- Top-right button: `Add`.
- Each folder row has a `Remove` button.
- Removing a folder updates persisted folder settings immediately.
- Adding a folder uses Android folder picker and persists read permission.

## 9. Direction Indicator Requirements

The direction indicator shows the current rotation direction from the script.

Current design:

- Circular outer ring (thin, low-opacity outline).
- Arc arrow inside the ring (thick, primary color).
  - Arc covers ~220° with a clear 140° gap so direction is obvious.
  - Solid arrow head at the arc end.
- Center dot decoration.
- Text label below: `CW` or `CCW`.
- Direction and strength indicators are visually separate:
  - Direction uses the circular arrow.
  - Strength uses a separate bar indicator next to it.
- The combined preview row should keep stable positions whether or not a CSV is loaded.
- If CSV direction is unavailable, fallback direction may be inferred from position changes.
- Visual should be intuitive and consistent with the app theme.

## 10. Script Preview Timeline Requirements

The script preview should look like a compact timeline strip.

Requirements:

- One timeline lane.
- Timeline displays a one-minute lookahead window from the current playback position.
- Red playhead is aligned to the left edge of that lookahead window.
- Long-pressing the script preview timeline shows a popup overlay with the full-file preview.
  - Popup appears while the finger is held down.
  - Popup disappears on release.
  - In the popup, the red playhead moves within the entire script/media timeline.
- Vertical marks represent script actions.
- Mark height indicates approximate strength.
- Mark color indicates approximate strength.
- Colors must be consistent with the app Material theme.
- Do not use unrelated bright custom colors.
- Timeline should be visually similar to a media editor/event strip.

## 11. Bottom Navigation Requirements

The app uses a bottom navigation bar with three tabs.

Tabs:

| Tab | Label | Icon | Content |
|-----|-------|------|---------|
| 1 | 播放 | Play triangle (Canvas) | Player screen with media, controls, and preview |
| 2 | 连接 | Two dots with line (Canvas) | Intiface connection placeholder (empty shell) |
| 3 | 设置 | Gear (Canvas) | Settings placeholder (empty shell) |

Behavior:

- Tapping a tab switches the visible page.
- The currently selected tab is highlighted with the primary theme color.
- Unselected tabs use the on-surface-variant color.
- All three pages remain alive in the composition (page stacking) so that playback is not interrupted when switching tabs.

## 12. Background Playback Requirements

Playback must not stop when:

- The user switches from the Play tab to the Connect or Settings tab.
- The user presses the Home button and hides the app.
- The user opens another app (the app is no longer in the foreground).

Implementation approach:

- All three main pages (Play, Connect, Settings) remain in the Compose tree at all times.
- Visibility is controlled by `alpha` and `zIndex`, not by adding/removing composables.
- The ExoPlayer instance is never released except when the app process is killed.
- The sync engine coroutine continues polling playback position across tab switches.

## 13. Data Model Requirements

`ScriptAction` must represent:

- `atMs`: action timestamp in milliseconds.
- `position`: strength/speed value from `0..100`.
- `clockwise`: optional rotation direction.

Direction semantics:

- `clockwise = true`: clockwise.
- `clockwise = false`: counterclockwise.
- `clockwise = null`: direction not provided by script.

## 14. Sync Behavior Requirements

`SyncEngine` converts playback time into device command state.

Rules:

- Use current playback position in milliseconds.
- Apply optional offset later when settings are implemented.
- Find latest applicable script action.
- Speed is `position / 100`.
- If `clockwise` exists in the script action, use it directly.
- If `clockwise` is missing, infer direction from position changes.
- On pause or stop, stop preview/device output.
- On seek backwards, reset sync pointer.

## 15. Verification Requirements

Every implementation change should pass:

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
```

Existing tests should cover:

- U.F.O. three-column CSV parsing.
- `1/10 second` timestamp conversion.
- Direction-column decoding.
- Decimal-second CSV parsing.
- Auto matching exact same-name CSV.
- Auto matching optional `UFO` suffix CSV.

## 16. Intiface Connection Implementation Notes

### Protocol Details

- Uses Buttplug protocol v2 (MessageVersion = 2) for maximum compatibility.
- JSON message format: `[{"TypeName":{"Id":N,...}}]` (type as object key, not `Type` field).
- All `Id` fields use PascalCase `Id` (not lowercase `id`).
- Handshake sequence: `RequestServerInfo` → `ServerInfo` → `RequestDeviceList`.
- Ping interval derived from `ServerInfo.MaxPingTime` (typically `MaxPingTime / 3`, minimum 200ms).
- WebSocket library auto-ping disabled (`connectionLostTimeout = 0`) to avoid conflict with Buttplug Ping.

### Known Issues

- Android 9+ requires `android:usesCleartextTraffic="true"` for `ws://` (non-TLS) connections.
- Android emulator uses `10.0.2.2` to reach host machine (not host's LAN IP).
- Intiface Central must bind to `0.0.0.0` (not `127.0.0.1`) to accept external connections.

## 17. Future Product Scope

1. Add sync offset settings.
2. Add SMB browsing.
3. Add SMB media playback.
4. Add SMB script auto matching using the same filename rules.
5. Implement embedded Intiface mode (direct BLE, no Intiface Central required).
6. Add robust error and connection state handling.
7. Add battery level display for connected devices.
8. Add device renaming / favorites.
