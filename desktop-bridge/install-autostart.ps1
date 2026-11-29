#Requires -Version 5.1
<#
  Installs two per-user shortcuts, no administrator rights required:

  1. Startup > DeepAI Code Remote Bridge
     Runs run-bridge-hidden.vbs at sign-in, so the bridge starts silently.

  2. Desktop > DeepAI Code Remote
     Launches DeepAI Code with the CDP port the bridge needs.

  Use -NoDesktopShortcut or -NoStartupShortcut to skip either one.
#>
[CmdletBinding()]
param(
    [switch]$NoDesktopShortcut,
    [switch]$NoStartupShortcut,
    [switch]$StartBridgeNow,
    [string]$AppPath
)

$ErrorActionPreference = "Stop"
$bridgeDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$vbs = Join-Path $bridgeDir "run-bridge-hidden.vbs"
$node = Get-Command node.exe -ErrorAction SilentlyContinue

if (-not $node) {
    Write-Error "Node.js was not found on PATH. Install Node.js 18 or newer first."
    exit 1
}
if (-not (Test-Path -LiteralPath $vbs)) {
    Write-Error "run-bridge-hidden.vbs is missing from $bridgeDir."
    exit 1
}

$shell = New-Object -ComObject WScript.Shell
$desktop = [Environment]::GetFolderPath("Desktop")
$startup = [Environment]::GetFolderPath("Startup")
$logs = Join-Path $bridgeDir "logs"
if (-not (Test-Path -LiteralPath $logs)) {
    New-Item -ItemType Directory -Path $logs | Out-Null
}

$programFilesX86 = ${env:ProgramFiles(x86)}
$appCandidates = @(
    $AppPath,
    $env:DEEPAI_EXE,
    (Join-Path $env:LOCALAPPDATA "Programs\deepai-code-desktop\DeepAI Code.exe"),
    (Join-Path $env:LOCALAPPDATA "Programs\DeepAI Code\DeepAI Code.exe"),
    (Join-Path $env:ProgramFiles "DeepAI Code\DeepAI Code.exe")
)
if ($programFilesX86) {
    $appCandidates += (Join-Path $programFilesX86 "DeepAI Code\DeepAI Code.exe")
}
$appPath = $null
foreach ($candidate in $appCandidates) {
    if ($candidate -and (Test-Path -LiteralPath $candidate)) {
        $appPath = $candidate
        break
    }
}

if (-not $NoStartupShortcut) {
    $startupLink = Join-Path $startup "DeepAI Code Remote Bridge.lnk"
    $shortcut = $shell.CreateShortcut($startupLink)
    $shortcut.TargetPath = Join-Path $env:WINDIR "System32\wscript.exe"
    $shortcut.Arguments = "//B //Nologo ""$vbs"""
    $shortcut.WorkingDirectory = $bridgeDir
    $shortcut.Description = "Start the DeepAI Code remote bridge silently"
    $shortcut.Save()
    Write-Host "Startup shortcut installed:" $startupLink
}

if (-not $NoDesktopShortcut) {
    if (-not $appPath) {
        Write-Warning "DeepAI Code.exe was not found. Set DEEPAI_EXE and run this script again for the desktop shortcut."
    } else {
        $desktopLink = Join-Path $desktop "DeepAI Code Remote.lnk"
        $shortcut = $shell.CreateShortcut($desktopLink)
        $shortcut.TargetPath = $appPath
        $shortcut.Arguments = "--remote-debugging-port=9222 --remote-allow-origins=*"
        $shortcut.WorkingDirectory = Split-Path -Parent $appPath
        $shortcut.IconLocation = "$appPath,0"
        $shortcut.Description = "DeepAI Code with the remote bridge debug port"
        $shortcut.Save()
        Write-Host "Desktop shortcut installed:" $desktopLink
    }
}

if ($StartBridgeNow) {
    $arguments = '//B //Nologo "{0}"' -f $vbs
    Start-Process -FilePath (Join-Path $env:WINDIR "System32\wscript.exe") -ArgumentList $arguments -WorkingDirectory $bridgeDir
    Write-Host "Bridge launch requested. Logs: $logs\bridge.log"
}

Write-Host ""
Write-Host "Done. Open http://127.0.0.1:3774/__bridge/pairing on this computer"
Write-Host "to display the pairing QR. The hidden launcher does not write it to the log."