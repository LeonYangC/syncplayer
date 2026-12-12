# SyncPlayer

SyncPlayer 播放本地媒体，并将脚本与 Intiface Central 设备输出同步。本仓库同时维护 Android 和 Windows 版本。

| 平台 | 源码 | 安装包 |
| --- | --- | --- |
| Android 7.0 及以上 | [app](app/) | `SyncPlayer-Android-debug.apk` |
| Windows 10/11 x64 | [windows](windows/) | `SyncPlayer-Windows-x64.zip` |

从 [GitHub Releases](https://github.com/LeonYangC/syncplayer/releases) 下载。Android 附件是使用调试签名的测试 APK。Windows ZIP 解压后运行 `SyncPlayer.exe`，所附 `vlc` 文件夹需与它放在一起。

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
