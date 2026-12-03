#Requires -Version 5.1
<#
  Installs a per-user background start for the bridge, no administrator rights
  required:

  1. Scheduled Task "DeepAI Code Remote Bridge"
     Runs run-bridge-hidden.vbs through wscript.exe at Windows sign-in, with
     no console window, no visible task and one instance only. The bridge
     itself refuses to bind port 3774 twice, so a second copy exits quietly.

  2. Desktop > DeepAI Code Remote
     Launches DeepAI Code with the CDP port the bridge needs.

  Switches:
    -NoScheduledTask / -NoStartupShortcut   skip the background start
    -NoDesktopShortcut                      skip the desktop shortcut
    -StartBridgeNow                         start the bridge immediately
    -AppPath <path>                         explicit DeepAI Code.exe
    -Uninstall                              remove the task and the shortcuts
#>
[CmdletBinding()]
param(
    [switch]$NoDesktopShortcut,
    [switch]$NoScheduledTask,
    [switch]$NoStartupShortcut,
    [switch]$StartBridgeNow,
    [switch]$Uninstall,
    [string]$AppPath
)

$ErrorActionPreference = "Stop"
$bridgeDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$vbs = Join-Path $bridgeDir "run-bridge-hidden.vbs"
$taskName = "DeepAI Code Remote Bridge"
$wscript = Join-Path $env:WINDIR "System32\wscript.exe"
$shell = New-Object -ComObject WScript.Shell
$desktop = [Environment]::GetFolderPath("Desktop")
$startup = [Environment]::GetFolderPath("Startup")
$logs = Join-Path $bridgeDir "logs"
$desktopLink = Join-Path $desktop "DeepAI Code Remote.lnk"
$legacyStartupLink = Join-Path $startup "DeepAI Code Remote Bridge.lnk"

function Remove-ScheduledTaskIfPresent {
    $existing = Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
    if ($null -ne $existing) {
        Unregister-ScheduledTask -TaskName $taskName -Confirm:$false
        Write-Host "Removed the scheduled task:" $taskName
    }
}

function Remove-ShortcutIfPresent([string]$path) {
    if (Test-Path -LiteralPath $path) {
        Remove-Item -LiteralPath $path -Force
        Write-Host "Removed:" $path
    }
}

if ($Uninstall) {
    Remove-ScheduledTaskIfPresent
    Remove-ShortcutIfPresent $legacyStartupLink
    Remove-ShortcutIfPresent $desktopLink
    Write-Host "Autostart entries removed. The bridge folder was not deleted."
    exit 0
}

$node = Get-Command node.exe -ErrorAction SilentlyContinue
if (-not $node) {
    Write-Error "Node.js was not found on PATH. Install Node.js 18 or newer first."
    exit 1
}
if (-not (Test-Path -LiteralPath $vbs)) {
    Write-Error "run-bridge-hidden.vbs is missing from $bridgeDir."
    exit 1
}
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

if (-not $NoScheduledTask -and -not $NoStartupShortcut) {
    try {
        $action = New-ScheduledTaskAction -Execute $wscript `
            -Argument ('//B //Nologo "{0}"' -f $vbs) `
            -WorkingDirectory $bridgeDir
        $trigger = New-ScheduledTaskTrigger -AtLogOn
        $settings = New-ScheduledTaskSettingsSet `
            -AllowStartIfOnBatteries `
            -DontStopIfGoingOnBatteries `
            -StartWhenAvailable `
            -MultipleInstances IgnoreNew `
            -ExecutionTimeLimit ([TimeSpan]::Zero) `
            -Hidden
        $principal = New-ScheduledTaskPrincipal `
            -UserId ([System.Security.Principal.WindowsIdentity]::GetCurrent().Name) `
            -LogonType Interactive `
            -RunLevel Limited
        Register-ScheduledTask -TaskName $taskName -Action $action -Trigger $trigger `
            -Settings $settings -Principal $principal -Force `
            -Description "Start the DeepAI Code remote bridge silently at sign-in" | Out-Null
        Write-Host "Scheduled task installed:" $taskName "(at Windows sign-in, hidden)"
        Remove-ShortcutIfPresent $legacyStartupLink
    } catch {
        Write-Warning ("Scheduled task registration failed: " + $_.Exception.Message)
        Write-Warning "Falling back to a Startup folder shortcut."
        $shortcut = $shell.CreateShortcut($legacyStartupLink)
        $shortcut.TargetPath = $wscript
        $shortcut.Arguments = "//B //Nologo ""$vbs"""
        $shortcut.WorkingDirectory = $bridgeDir
        $shortcut.Description = "Start the DeepAI Code remote bridge silently"
        $shortcut.Save()
        Write-Host "Startup shortcut installed:" $legacyStartupLink
    }
}

if (-not $NoDesktopShortcut) {
    if (-not $appPath) {
        Write-Warning "DeepAI Code.exe was not found. Set DEEPAI_EXE and run this script again for the desktop shortcut."
    } else {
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
    Start-Process -FilePath $wscript -ArgumentList ('//B //Nologo "{0}"' -f $vbs) -WorkingDirectory $bridgeDir
    Write-Host "Bridge launch requested. Logs: $logs\bridge.log"
}

Write-Host ""
Write-Host "Done. Run start.bat to show a pairing QR and pair a phone."
Write-Host "The background bridge logs to $logs\bridge.log and never prints the token."
