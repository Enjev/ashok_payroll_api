@echo off
:: ============================================================
::  eSSL Attendance Sync Agent — Windows Service Installer
::  Run as Administrator on the eSSL server machine.
::
::  Prerequisites:
::    1. Place nssm.exe in this folder (download from https://nssm.cc/download)
::    2. Build the .exe first with build_exe.bat, OR point AGENT_EXE at
::       the python.exe + script path if running from source.
::    3. Run this script as Administrator.
:: ============================================================

setlocal

:: ── Configuration ────────────────────────────────────────────────────────────
set SERVICE_NAME=EsslSyncAgent
set SERVICE_DISPLAY=eSSL Attendance Sync Agent
set SERVICE_DESC=Pulls fingerprint punch records from eSSL eTimeTrackLite and syncs them to the cloud payroll system.

:: Path to the compiled .exe (built by build_exe.bat)
set AGENT_DIR=%~dp0dist\sync_agent
set AGENT_EXE=%AGENT_DIR%\sync_agent.exe

:: Where to store logs (the service will write stdout/stderr here)
set LOG_DIR=C:\ProgramData\EsslSyncAgent\logs
set LOG_OUT=%LOG_DIR%\agent_stdout.log
set LOG_ERR=%LOG_DIR%\agent_stderr.log

:: NSSM path (must be in same folder as this script)
set NSSM=%~dp0nssm.exe
:: ─────────────────────────────────────────────────────────────────────────────

echo.
echo  eSSL Attendance Sync Agent — Service Installer
echo  ================================================
echo.

:: Check for admin rights
net session >nul 2>&1
if %errorLevel% neq 0 (
    echo  ERROR: Please run this script as Administrator.
    pause
    exit /b 1
)

:: Check NSSM exists
if not exist "%NSSM%" (
    echo  ERROR: nssm.exe not found at %NSSM%
    echo  Download NSSM from https://nssm.cc/download and place nssm.exe
    echo  in the same folder as this script.
    pause
    exit /b 1
)

:: Check the agent exe exists
if not exist "%AGENT_EXE%" (
    echo  ERROR: sync_agent.exe not found at %AGENT_EXE%
    echo  Run build_exe.bat first to compile the agent.
    pause
    exit /b 1
)

:: Create log directory
if not exist "%LOG_DIR%" mkdir "%LOG_DIR%"

:: Remove existing service if present (clean reinstall)
sc query "%SERVICE_NAME%" >nul 2>&1
if %errorLevel% equ 0 (
    echo  Removing existing service "%SERVICE_NAME%"...
    "%NSSM%" stop  "%SERVICE_NAME%" >nul 2>&1
    "%NSSM%" remove "%SERVICE_NAME%" confirm
)

echo  Installing service "%SERVICE_NAME%"...

:: Install via NSSM
"%NSSM%" install "%SERVICE_NAME%" "%AGENT_EXE%"
"%NSSM%" set "%SERVICE_NAME%" DisplayName  "%SERVICE_DISPLAY%"
"%NSSM%" set "%SERVICE_NAME%" Description  "%SERVICE_DESC%"
"%NSSM%" set "%SERVICE_NAME%" AppDirectory "%AGENT_DIR%"

:: Logging — redirect stdout/stderr to files
"%NSSM%" set "%SERVICE_NAME%" AppStdout     "%LOG_OUT%"
"%NSSM%" set "%SERVICE_NAME%" AppStderr     "%LOG_ERR%"
"%NSSM%" set "%SERVICE_NAME%" AppRotateFiles 1
"%NSSM%" set "%SERVICE_NAME%" AppRotateBytes 10485760

:: Start type — auto (starts on every boot without login)
"%NSSM%" set "%SERVICE_NAME%" Start SERVICE_AUTO_START

:: Restart on failure — restart immediately, no delay
"%NSSM%" set "%SERVICE_NAME%" AppExit Default Restart
"%NSSM%" set "%SERVICE_NAME%" AppRestartDelay 5000

echo.
echo  Starting service...
"%NSSM%" start "%SERVICE_NAME%"

echo.
sc query "%SERVICE_NAME%"

echo.
echo  ✓ Service installed and started successfully.
echo  ✓ Status page: http://localhost:9090/
echo  ✓ Logs: %LOG_DIR%
echo.
echo  NEXT STEPS:
echo    1. Reboot this server and confirm the service starts automatically.
echo    2. Open http://localhost:9090/ and verify "Last Run" shows a recent time.
echo.
pause
endlocal
