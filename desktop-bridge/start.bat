@echo off
setlocal EnableExtensions EnableDelayedExpansion
title DeepAI Code Remote - Desktop Bridge
cd /d "%~dp0"

echo ==========================================================
echo   DeepAI Code Remote - Desktop Bridge
echo ==========================================================
echo.

where node >nul 2>&1
if errorlevel 1 (
    echo Node.js 18 or newer is required.
    echo Download it from https://nodejs.org and run this file again.
    echo.
    pause
    exit /b 1
)
node -e "process.exit(Number(process.versions.node.split('.')[0]) >= 18 ? 0 : 1)"
if errorlevel 1 (
    echo Node.js 18 or newer is required. Installed version is too old.
    echo Download the current LTS from https://nodejs.org and run this file again.
    echo.
    pause
    exit /b 1
)

rem ---------------------------------------------------------------------------
rem Locate the DeepAI Code executable.
rem ---------------------------------------------------------------------------
set "APP_EXE="
if defined DEEPAI_EXE if exist "%DEEPAI_EXE%" set "APP_EXE=%DEEPAI_EXE%"
if not defined APP_EXE if exist "%LOCALAPPDATA%\Programs\deepai-code-desktop\DeepAI Code.exe" set "APP_EXE=%LOCALAPPDATA%\Programs\deepai-code-desktop\DeepAI Code.exe"
if not defined APP_EXE if exist "%LOCALAPPDATA%\Programs\DeepAI Code\DeepAI Code.exe" set "APP_EXE=%LOCALAPPDATA%\Programs\DeepAI Code\DeepAI Code.exe"
if not defined APP_EXE if exist "%ProgramFiles%\DeepAI Code\DeepAI Code.exe" set "APP_EXE=%ProgramFiles%\DeepAI Code\DeepAI Code.exe"
if not defined APP_EXE if exist "%ProgramFiles(x86)%\DeepAI Code\DeepAI Code.exe" set "APP_EXE=%ProgramFiles(x86)%\DeepAI Code\DeepAI Code.exe"

if not defined APP_EXE (
    for /f "delims=" %%P in ('dir /b /s "%LOCALAPPDATA%\Programs\DeepAI Code.exe" 2^>nul') do if not defined APP_EXE set "APP_EXE=%%P"
)
if not defined APP_EXE (
    for /f "delims=" %%P in ('dir /b /s "%ProgramFiles%\DeepAI Code.exe" 2^>nul') do if not defined APP_EXE set "APP_EXE=%%P"
)

if defined APP_EXE (
    echo App: !APP_EXE!
) else (
    echo Could not find "DeepAI Code.exe".
    echo Set DEEPAI_EXE to the full path of the app and run start.bat again.
    echo The bridge will start anyway and keep retrying the debug port.
)
echo.

rem ---------------------------------------------------------------------------
rem Make sure the app is listening on the CDP port.
rem ---------------------------------------------------------------------------
call :checkport
if not errorlevel 1 (
    echo DeepAI Code is already listening on port 9222.
    goto server
)

if not defined APP_EXE goto server

tasklist /FI "IMAGENAME eq DeepAI Code.exe" 2>nul | findstr /I /C:"DeepAI Code.exe" >nul
if errorlevel 1 goto startapp

echo DeepAI Code is running without the remote debugging port.
choice /C YN /N /M "Restart DeepAI Code now so the bridge can attach? [Y/N] "
if errorlevel 2 goto server
echo Closing DeepAI Code...
taskkill /IM "DeepAI Code.exe" /F >nul 2>&1
timeout /t 3 /nobreak >nul

:startapp
echo Starting DeepAI Code with remote debugging...
start "" "!APP_EXE!" --remote-debugging-port=9222 --remote-allow-origins=*
echo Waiting for port 9222...
set /A TRIES=0

:waitloop
call :checkport
if not errorlevel 1 goto portready
set /A TRIES+=1
if !TRIES! GEQ 60 goto porttimeout
timeout /t 1 /nobreak >nul
goto waitloop

:porttimeout
echo Warning: port 9222 did not open within 60 seconds.
echo The bridge will keep retrying in the background.
goto server

:portready
echo Debug port 9222 is ready.

rem ---------------------------------------------------------------------------
rem Install dependencies once, then start the bridge.
rem ---------------------------------------------------------------------------
:server
echo.
if not exist "node_modules\http-proxy\package.json" (
    echo Installing dependencies...
    call npm install
    if errorlevel 1 (
        echo.
        echo npm install failed. Check your internet connection and try again.
        pause
        exit /b 1
    )
)

echo Starting the bridge...
echo If Windows Firewall asks, allow Node.js on private networks.
echo.
node server.js %*
set "RC=%ERRORLEVEL%"
if not "%RC%"=="0" (
    echo.
    echo The bridge stopped with exit code %RC%.
    pause
)
endlocal & exit /b %RC%

rem ---------------------------------------------------------------------------
rem Subroutines
rem ---------------------------------------------------------------------------
:checkport
powershell -NoProfile -ExecutionPolicy Bypass -Command "if (Get-NetTCPConnection -State Listen -LocalPort 9222 -ErrorAction SilentlyContinue) { exit 0 } else { exit 1 }" >nul 2>&1
exit /b %errorlevel%