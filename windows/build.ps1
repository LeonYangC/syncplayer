param([switch]$Test, [string]$OutputDirectory)

$ErrorActionPreference = 'Stop'
$compiler = Join-Path $env:WINDIR 'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
if (-not (Test-Path -LiteralPath $compiler)) {
    throw 'The 64-bit .NET Framework 4.8 compiler is required.'
}

$output = if ($OutputDirectory) { $OutputDirectory } else { Join-Path (Split-Path $PSScriptRoot -Parent) 'build/windows' }
New-Item -ItemType Directory -Path $output -Force | Out-Null
$output = (Resolve-Path -LiteralPath $output).Path
$sources = Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.cs' -File | Select-Object -ExpandProperty FullName
$references = @('/reference:System.Windows.Forms.dll', '/reference:System.Drawing.dll', '/reference:System.Web.Extensions.dll')
$options = @('/nologo', '/optimize+', '/platform:x64', '/codepage:65001', '/langversion:5', '/warnaserror+')
$executable = Join-Path $output 'SyncPlayer.exe'
$manifest = Join-Path $PSScriptRoot 'windows.manifest'
& $compiler @options @references /target:winexe "/win32manifest:$manifest" "/out:$executable" @sources
if ($LASTEXITCODE -ne 0) { throw "Windows build failed (exit $LASTEXITCODE)." }
Write-Host $executable

if ($Test) {
    $testFiles = @(Get-ChildItem -LiteralPath (Join-Path $PSScriptRoot 'Tests') -Filter '*.cs' -File | Select-Object -ExpandProperty FullName)
    $testExe = Join-Path $output 'SyncPlayer.Tests.exe'
    & $compiler @options @references /target:exe /main:SyncPlayer.Windows.Verification "/out:$testExe" @sources @testFiles
    if ($LASTEXITCODE -ne 0) { throw "Windows test build failed (exit $LASTEXITCODE)." }
    & $testExe
    if ($LASTEXITCODE -ne 0) { throw "Windows tests failed (exit $LASTEXITCODE)." }
}
