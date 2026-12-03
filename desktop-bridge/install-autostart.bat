@echo off
setlocal EnableExtensions
title DeepAI Code Remote - Install autostart
cd /d "%~dp0"

echo ==========================================================
echo   DeepAI Code Remote - Autostart installer
echo ==========================================================
echo.
echo This registers a per-user Scheduled Task that starts the
echo bridge silently at Windows sign-in (wscript.exe, no console
echo window, one instance only) and a desktop shortcut that
echo launches DeepAI Code with the debug port.
echo No administrator rights are required.
echo.

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0install-autostart.ps1" %*
set "RC=%ERRORLEVEL%"
if not "%RC%"=="0" (
    echo.
    echo Installation failed with exit code %RC%.
)
echo.
pause
endlocal & exit /b %RC%
