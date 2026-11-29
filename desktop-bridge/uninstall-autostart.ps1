#Requires -Version 5.1
<#
  Removes the shortcuts created by install-autostart.bat.
  It does not delete the bridge folder or stop a running bridge process.
#>
[CmdletBinding()]
param()

$ErrorActionPreference = "Stop"
$desktop = [Environment]::GetFolderPath("Desktop")
$startup = [Environment]::GetFolderPath("Startup")
$targets = @(
    (Join-Path $desktop "DeepAI Code Remote.lnk"),
    (Join-Path $startup "DeepAI Code Remote Bridge.lnk")
)

foreach ($target in $targets) {
    if (Test-Path -LiteralPath $target) {
        Remove-Item -LiteralPath $target -Force
        Write-Host "Removed:" $target
    }
}
Write-Host "Autostart entries removed."
