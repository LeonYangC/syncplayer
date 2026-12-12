# SyncPlayer

SyncPlayer 是一款 **Android 和 Windows 本地音视频脚本同步播放器**。播放媒体时，它通过 **Intiface Central / Buttplug WebSocket** 把当前脚本动作发送到设备。Android 版支持 **VORZE U.F.O. TW（Vorze UFO TW）单轨和双轨 CSV**。Windows 版可以同时使用 **Funscript 位置轨**和 **CSV 旋转轨**，并分别分配设备通道。

**English summary.** SyncPlayer is a local audio and video player for Android and Windows with Intiface Central device synchronization. Android supports single- and dual-channel Vorze U.F.O. TW rotation CSV scripts. Windows can play a Funscript position track alongside CSV rotation tracks, with independent channel routing and script pause controls. Features include automatic script matching, a script timeline, and sidecar subtitles.

## 下载与安装

从 [GitHub Releases](https://github.com/LeonYangC/syncplayer/releases) 下载对应平台的附件。仓库为私有，下载需要登录有读取权限的 GitHub 账号。

| 平台 | 安装包 | 使用方式 |
| --- | --- | --- |
| Android 7.0 及以上 | `SyncPlayer-Android-debug.apk` | 调试签名的测试 APK，可在设备上侧载 |
| Windows 10/11 x64 | `SyncPlayer-Windows-x64.zip` | 解压后运行 `SyncPlayer.exe`，保留旁边的 `vlc` 文件夹 |

Release 同时提供 `SHA256SUMS.txt`，可用于核对安装包的 SHA-256 校验值。

## 平台功能

| 能力 | Android | Windows |
| --- | --- | --- |
| 播放引擎 | Media3 / ExoPlayer | LibVLC 3 |
| 脚本 | U.F.O. CSV 单轨与双轨旋转 | Funscript 位置轨、U.F.O. CSV 单轨与双轨旋转，可同时加载 |
| 设备通道 | 选择一个兼容的旋转设备，按设备能力自动分配左右通道 | 为 Funscript、CSV 左轨和 CSV 右轨分别选择设备通道，可分配到同一设备或不同设备 |
| 脚本预览 | 未来一分钟热力图，长按展开完整时间轴 | 完整时间轴、点击定位、光标附近约 30 秒的悬浮放大 |
| 外挂字幕 | SRT、WebVTT（VTT）、ASS、SSA | SRT、WebVTT（VTT）、ASS、SSA |
| 悬浮字幕 | SRT、VTT，可拖动、触摸穿透 | SRT、VTT，可拖动、鼠标穿透，并可调整字号和背景透明度 |
| Buttplug 版本 | V2 | 优先 V4，兼容 V3 和 V2 |

### Android 播放

- 从选定媒体目录浏览子目录和封面，自动记住媒体目录。当前文件播放结束后按目录顺序播放下一项。
- 从媒体目录和已配置的脚本目录自动匹配 CSV，也可手动选择。支持自动匹配和手动切换外挂字幕。
- 使用 MediaSession 前台服务进行后台播放。切换页面或将应用移到后台时，设备同步会随播放继续。
- 旋转强度可在 0% 至 200% 之间调整。尚未连接设备时也可以查看脚本时间轴。

### Windows 播放

- 支持媒体目录、文件选择和拖放。回到上层目录时先显示缓存列表并恢复滚动位置，再在后台检查变化。封面按需加载并保持原比例。
- 中央播放器支持快进或后退 10 秒、直接点击进度条跳转，以及拖动预览时间。两侧角括号可独立折叠媒体库和 Intiface 连接栏。
- 音频播放时在主窗口显示当前字幕。视频使用 LibVLC 渲染外挂字幕。最小化窗口时可以继续播放，也可以根据需要打开悬浮字幕。
- Funscript 和 CSV 都有独立的暂停和继续按钮。暂停 CSV 会同时暂停它的左右两轨，媒体和另一份脚本继续运行。恢复时从当前播放位置接上。
- 可调节 CSV 旋转强度、脚本同步偏移和采样间隔。同步偏移为正值时，脚本输出相对于媒体提前。

两端均支持常见本地媒体扩展名，包括 MP3、WAV、FLAC、AAC、OGG、M4A、MP4、MKV、AVI、MOV、WebM 和 3GP。实际解码能力取决于对应播放引擎和文件内的编码。

## 脚本格式与自动匹配

| 格式 | 字段 | 含义 |
| --- | --- | --- |
| `.funscript` | JSON `actions` 中的 `at` 和 `pos` | 时间为毫秒，位置范围为 0–100。Windows 会在相邻位置间插值，并读取 `inverted` 与显式设置的 `range` |
| U.F.O. 单轨 `.csv` | `time,direction,strength` | 时间为十分之一秒，方向 `0` 为逆时针、`1` 为顺时针，强度范围为 0–100 |
| U.F.O. 双轨 `.csv` | `time,leftDirection,leftStrength,rightDirection,rightStrength` | 时间共用，左右通道各自指定旋转方向与强度 |
| 通用 `.csv` | 时间与数值列，例如 `seconds,value` | 支持逗号、分号或制表符分列，也可读取 0–1 的归一化数值 |

例如，以下文件放在同一目录时，Windows 版会为媒体匹配 Funscript、CSV 和外挂字幕。Android 版可以匹配其中的 CSV 和字幕。

```text
Demo.mp4
Demo.funscript
DemoUFO.csv
Demo.srt
```

CSV 匹配接受同名文件和可选的 `UFO` 后缀，也能对规范化后的文件名进行模糊匹配。两端都可配置额外的脚本目录。Windows 另支持 `Demo.mp4.funscript` 形式，也可把媒体和脚本一起拖入播放器来指定本次播放使用的文件。

## 连接 Intiface Central

1. 在 Intiface Central 中启动服务。服务和播放器在同一设备上时，可使用 `ws://127.0.0.1:12345`。使用局域网中的另一台设备时，将 `127.0.0.1` 换成服务端的局域网地址。
2. 在 SyncPlayer 的连接面板输入地址并扫描设备。设备及其支持的位置或旋转通道由 Intiface Central 提供。
3. Windows 版为每条脚本轨选择相应通道，也可使用「自动分配」，然后点击「启用输出」。Android 版选择兼容的旋转设备即可。
4. 打开媒体并确认已加载脚本。Windows 可利用完整时间轴和悬浮放大核对同步位置。

Windows 在播放暂停、跳转、切换媒体或断开时会停止当前输出，恢复后按新的媒体时间重新同步。使用旧版 Buttplug 协议且两份脚本共用一台设备时，已发出的短位置动作可能会在单独暂停 Funscript 后执行完毕。

## 构建与打包

双端打包在 Windows x64 上运行。Android 需要 JDK 21 和 Android SDK 36，可在 Android Studio 中安装 SDK。Windows 使用 .NET Framework 4.8 的编译器和 [VideoLAN VLC 3 x64](https://get.videolan.org/vlc/last/win64/)。

```powershell
.\package.ps1 -VlcDirectory 'C:\Program Files\VideoLAN\VLC'
```

也可以将 `-VlcDirectory` 指向解压后的 VLC 便携目录。脚本会编译并测试两端，在 `build/dist` 输出 APK、Windows ZIP 和 `SHA256SUMS.txt`。Android 依赖已缓存时可加 `-Offline`。Windows 包保留 VLC 的许可证，VLC 对应源码可从 [VideoLAN 版本目录](https://download.videolan.org/pub/videolan/vlc/) 获取。

单独开发时可运行以下命令。Windows 的播放测试会在 `build/windows/vlc` 或系统安装位置查找 VLC。

```powershell
.\gradlew.bat assembleDebug testDebugUnitTest
.\windows\build.ps1 -Test
```

[产品需求和平台功能](documents/PRD.md)
