#Requires -Version 5.1
<#
  Removes everything install-autostart.bat created: the "DeepAI Code Remote
  Bridge" scheduled task and the desktop shortcut. It does not delete the
  bridge folder and it does not stop a running bridge process.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$bridgeDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$taskName = "DeepAI Code Remote Bridge"
$desktop = [Environment]::GetFolderPath("Desktop")
$startup = [Environment]::GetFolderPath("Startup")
$targets = @(
    (Join-Path $desktop "DeepAI Code Remote.lnk"),
    (Join-Path $startup "DeepAI Code Remote Bridge.lnk")
)

try {
    $existing = Get-ScheduledTask -TaskName $taskName -ErrorAction SilentlyContinue
    if ($null -ne $existing) {
        Unregister-ScheduledTask -TaskName $taskName -Confirm:$false
        Write-Host "Removed the scheduled task:" $taskName
    }
} catch {
    Write-Warning ("Could not remove the scheduled task: " + $_.Exception.Message)
}

foreach ($target in $targets) {
    if (Test-Path -LiteralPath $target) {
        Remove-Item -LiteralPath $target -Force
        Write-Host "Removed:" $target
    }
}
Write-Host "Autostart entries removed. The bridge folder was not deleted."
