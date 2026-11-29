@echo off
setlocal EnableExtensions
title DeepAI Code Remote - Remove autostart
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0uninstall-autostart.ps1"
echo.
pause
endlocal
