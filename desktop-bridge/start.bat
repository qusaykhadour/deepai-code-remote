@echo off
setlocal EnableExtensions EnableDelayedExpansion
title DeepAI Code Remote - start and pair
cd /d "%~dp0"

set "PORT=3774"
set "BRIDGE_PORT=%PORT%"
set "CDP_PORT=9222"
set "VBS=%~dp0run-bridge-hidden.vbs"

echo ==========================================================
echo   DeepAI Code Remote - bridge and phone pairing
echo ==========================================================
echo.
echo This window restarts the bridge, shows one pairing QR, and
echo closes itself as soon as the phone is paired. The bridge
echo keeps running in the background afterwards.
echo.

where node >nul 2>&1
if errorlevel 1 goto nonode
node -e "process.exit(Number(process.versions.node.split('.')[0]) >= 18 ? 0 : 1)"
if errorlevel 1 goto nonode

rem ---------------------------------------------------------------------------
rem 1. Stop only the node.exe process that owns the bridge port.
rem ---------------------------------------------------------------------------
echo Stopping the previous bridge on port %PORT%...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$conns = @(Get-NetTCPConnection -State Listen -LocalPort %PORT% -ErrorAction SilentlyContinue); $stopped = 0; foreach ($c in $conns) { $p = Get-Process -Id $c.OwningProcess -ErrorAction SilentlyContinue; if ($p -and $p.ProcessName -eq 'node') { Stop-Process -Id $p.Id -Force -ErrorAction SilentlyContinue; $stopped = $stopped + 1 } }; if ($stopped -gt 0) { Write-Host ('Stopped ' + $stopped + ' bridge process.') } else { Write-Host 'No bridge process was running.' }"

set /A WAIT=0
:waitfree
powershell -NoProfile -ExecutionPolicy Bypass -Command "if (Get-NetTCPConnection -State Listen -LocalPort %PORT% -ErrorAction SilentlyContinue) { exit 1 } else { exit 0 }" >nul 2>&1
if errorlevel 1 (
    set /A WAIT+=1
    if !WAIT! GEQ 20 goto portbusy
    timeout /t 1 /nobreak >nul
    goto waitfree
)

rem Fresh pairing run: forget the previous "a phone is already paired" flag.
if exist ".bridge-data\pairing.json" del /q ".bridge-data\pairing.json" >nul 2>&1

rem ---------------------------------------------------------------------------
rem 2. Make sure DeepAI Code listens on the debug port.
rem ---------------------------------------------------------------------------
call :checkport
if not errorlevel 1 (
    echo DeepAI Code is already listening on port %CDP_PORT%.
    goto deps
)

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

if not defined APP_EXE (
    echo Could not find "DeepAI Code.exe".
    echo Set DEEPAI_EXE to its full path if the workspace shows the setup page.
    goto deps
)

tasklist /FI "IMAGENAME eq DeepAI Code.exe" 2>nul | findstr /I /C:"DeepAI Code.exe" >nul
if errorlevel 1 goto startapp

echo DeepAI Code is running without the debug port.
choice /C YN /T 10 /D Y /N /M "Restart it so the bridge can attach? [Y/N] "
if errorlevel 2 goto deps
echo Closing DeepAI Code...
taskkill /IM "DeepAI Code.exe" /F >nul 2>&1
timeout /t 3 /nobreak >nul

:startapp
echo Starting DeepAI Code with the debug port...
start "" "!APP_EXE!" --remote-debugging-port=%CDP_PORT% --remote-allow-origins=*
set /A TRIES=0
:waitcdp
call :checkport
if not errorlevel 1 goto cdpready
set /A TRIES+=1
if !TRIES! GEQ 60 goto cdptimeout
timeout /t 1 /nobreak >nul
goto waitcdp

:cdptimeout
echo Warning: port %CDP_PORT% did not open within 60 seconds.
echo The bridge keeps retrying in the background.
goto deps

:cdpready
echo Debug port %CDP_PORT% is ready.

rem ---------------------------------------------------------------------------
rem 3. Install dependencies once, then start the bridge hidden.
rem ---------------------------------------------------------------------------
:deps
if not exist "node_modules\http-proxy\package.json" (
    echo Installing bridge dependencies...
    call npm install
    if errorlevel 1 (
        echo.
        echo npm install failed. Check the internet connection and run start.bat again.
        echo.
        pause
        exit /b 1
    )
)

if not exist "%VBS%" (
    echo run-bridge-hidden.vbs is missing from this folder.
    echo Extract deepai-desktop-bridge.zip again and retry.
    echo.
    pause
    exit /b 1
)

echo Starting the bridge in the background...
start "" "%WINDIR%\System32\wscript.exe" //B //Nologo "%VBS%"

set /A HWAIT=0
:waithealth
powershell -NoProfile -ExecutionPolicy Bypass -Command "try { $r = Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 'http://127.0.0.1:%PORT%/__bridge/health'; if ($r.StatusCode -eq 200) { exit 0 } } catch { }; exit 1" >nul 2>&1
if not errorlevel 1 goto ready
set /A HWAIT+=1
if !HWAIT! GEQ 60 goto nothealthy
timeout /t 1 /nobreak >nul
goto waithealth

:nothealthy
echo.
echo The bridge did not answer on port %PORT% within 60 seconds.
echo Open logs\bridge.log, then run start.bat again.
echo.
pause
exit /b 1

:ready
echo Bridge is running in the background on port %PORT%.
echo Opening the pairing window. It closes by itself once the phone is paired.
echo.
start "DeepAI Code Remote - Pair a phone" /d "%CD%" cmd /c node pair-window.js
endlocal & exit /b 0

:portbusy
echo.
echo Port %PORT% is still used by another program that is not node.exe.
echo Close it, then run start.bat again.
echo.
pause
exit /b 1

:nonode
echo.
echo Node.js 18 or newer is required.
echo Install the current LTS from https://nodejs.org and run start.bat again.
echo.
pause
exit /b 1

rem ---------------------------------------------------------------------------
rem Subroutines
rem ---------------------------------------------------------------------------
:checkport
powershell -NoProfile -ExecutionPolicy Bypass -Command "if (Get-NetTCPConnection -State Listen -LocalPort %CDP_PORT% -ErrorAction SilentlyContinue) { exit 0 } else { exit 1 }" >nul 2>&1
exit /b %errorlevel%
