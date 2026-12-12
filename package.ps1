param(
    [string]$VlcDirectory,
    [switch]$Offline
)

$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
if (-not $VlcDirectory) {
    $bundledVlc = Join-Path $root 'build/windows/vlc'
    $installedVlc = Join-Path $env:ProgramFiles 'VideoLAN/VLC'
    $VlcDirectory = @($bundledVlc, $installedVlc) | Where-Object {
        Test-Path -LiteralPath (Join-Path $_ 'libvlc.dll') -PathType Leaf
    } | Select-Object -First 1
}
if (-not $VlcDirectory) {
    throw 'Install 64-bit VLC 3 or pass -VlcDirectory with the extracted VideoLAN runtime folder.'
}
$vlc = (Resolve-Path -LiteralPath $VlcDirectory).Path
foreach ($file in @('libvlc.dll', 'libvlccore.dll', 'COPYING.txt')) {
    if (-not (Test-Path -LiteralPath (Join-Path $vlc $file) -PathType Leaf)) {
        throw "VLC runtime is missing $file."
    }
}
if (-not (Test-Path -LiteralPath (Join-Path $vlc 'plugins') -PathType Container)) {
    throw 'VLC runtime is missing its plugins directory.'
}

$build = Join-Path $root 'build'
New-Item -ItemType Directory -Path $build -Force | Out-Null
$build = (Resolve-Path -LiteralPath $build).Path
$stage = Join-Path $build ('package-' + [Guid]::NewGuid().ToString('N'))
$dist = Join-Path $build 'dist'
New-Item -ItemType Directory -Path $stage, $dist -Force | Out-Null

try {
    $gradleArguments = @('assembleDebug', 'testDebugUnitTest')
    if ($Offline) { $gradleArguments += '--offline' }
    Push-Location -LiteralPath $root
    try {
        & .\gradlew.bat @gradleArguments
        if ($LASTEXITCODE -ne 0) { throw "Android build or tests failed (exit $LASTEXITCODE)." }
    } finally {
        Pop-Location
    }

    Copy-Item -LiteralPath $vlc -Destination (Join-Path $stage 'vlc') -Recurse
    & (Join-Path $root 'windows/build.ps1') -OutputDirectory $stage -Test

    $windowsPackage = Join-Path $stage 'SyncPlayer-Windows-x64.zip'
    $apk = Join-Path $stage 'SyncPlayer-Android-debug.apk'
    Copy-Item -LiteralPath (Join-Path $root 'app/build/outputs/apk/debug/app-debug.apk') -Destination $apk
    @(
        'SyncPlayer for Windows 10/11 x64'
        'Extract this ZIP and run SyncPlayer.exe with the vlc folder next to it.'
        ''
        'The VLC runtime is from VideoLAN. The upstream license is in vlc/COPYING.txt.'
        'VLC source and release archives: https://download.videolan.org/pub/videolan/vlc/'
    ) | Set-Content -LiteralPath (Join-Path $stage 'README.txt') -Encoding ASCII

    & tar.exe -a -cf $windowsPackage -C $stage SyncPlayer.exe README.txt vlc
    if ($LASTEXITCODE -ne 0) { throw "Windows packaging failed (exit $LASTEXITCODE)." }

    Add-Type -AssemblyName System.IO.Compression.FileSystem
    foreach ($package in @($apk, $windowsPackage)) {
        $archive = [IO.Compression.ZipFile]::OpenRead($package)
        try {
            $required = if ($package -eq $apk) { @('AndroidManifest.xml', 'classes.dex') }
                else { @('SyncPlayer.exe', 'vlc/libvlc.dll', 'vlc/COPYING.txt') }
            foreach ($entry in $required) {
                if (-not $archive.GetEntry($entry)) { throw "Missing $entry from $package." }
            }
        } finally {
            $archive.Dispose()
        }
    }

    $checksums = Join-Path $stage 'SHA256SUMS.txt'
    @($apk, $windowsPackage) | ForEach-Object {
        (Get-FileHash -Algorithm SHA256 -LiteralPath $_).Hash.ToLowerInvariant() + '  ' + (Split-Path $_ -Leaf)
    } | Set-Content -LiteralPath $checksums -Encoding ASCII
    Copy-Item -LiteralPath $apk, $windowsPackage, $checksums -Destination $dist -Force
    Get-Item -LiteralPath (Join-Path $dist 'SyncPlayer-Android-debug.apk'), (Join-Path $dist 'SyncPlayer-Windows-x64.zip'), (Join-Path $dist 'SHA256SUMS.txt') |
        Select-Object FullName, Length
} finally {
    $stageItem = Get-Item -LiteralPath $stage
    if ($stageItem.Parent.FullName -eq $build -and -not ($stageItem.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
        Remove-Item -LiteralPath $stageItem.FullName -Recurse -Force
    }
}
