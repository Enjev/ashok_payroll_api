@echo off
:: ============================================================
::  eSSL Attendance Sync Agent v2 — PyInstaller Build Script
::
::  Run on a Windows build machine with Python 3.11+.
::  Output: dist\sync_agent\  (self-contained, no Python needed on server)
::
::  Usage:
::    build_exe.bat            (normal build)
::    build_exe.bat --clean    (wipe previous build first)
:: ============================================================

setlocal
set "AGENT_NAME=sync_agent"
set "DIST_DIR=dist\%AGENT_NAME%"

echo.
echo  eSSL Sync Agent — Build Script
echo  ================================
echo  Python: & python --version
echo.

:: ── Install / upgrade tools ──────────────────────────────────────────────────
echo [1/4] Installing dependencies...
pip install --upgrade pip --quiet
pip install --upgrade pyinstaller --quiet
pip install -r requirements.txt --quiet

:: ── Clean previous build (optional) ──────────────────────────────────────────
if "%1"=="--clean" (
    echo [2/4] Cleaning previous build...
    if exist build     rmdir /s /q build
    if exist dist      rmdir /s /q dist
    if exist "*.spec"  del /q "*.spec"
) else (
    echo [2/4] Skipping clean (pass --clean to wipe previous build^)
)

:: ── PyInstaller build ─────────────────────────────────────────────────────────
echo [3/4] Building executable...
pyinstaller ^
    --name "%AGENT_NAME%" ^
    --onedir ^
    --noconfirm ^
    --clean ^
    --log-level WARN ^
    --hidden-import sqlite3 ^
    --hidden-import configparser ^
    --hidden-import logging.handlers ^
    --collect-submodules urllib3 ^
    --add-data "dashboard.html;." ^
    sync_agent.py

if %errorLevel% neq 0 (
    echo.
    echo  ERROR: PyInstaller build failed. See output above.
    pause
    exit /b 1
)

:: ── Copy runtime files into the dist folder ───────────────────────────────────
echo [4/4] Packaging deployment bundle...
copy /y config.ini          "%DIST_DIR%\config.ini"
copy /y install_service.bat "%DIST_DIR%\install_service.bat"
copy /y README.md           "%DIST_DIR%\README.md"

:: Create placeholder log and data dirs
if not exist "%DIST_DIR%\logs" mkdir "%DIST_DIR%\logs"

echo.
echo  ====================================================
echo   Build complete!
echo   Output folder: %DIST_DIR%\
echo  ====================================================
echo.
echo  DEPLOYMENT STEPS:
echo    1. Edit  %DIST_DIR%\config.ini
echo       ^- Set payroll_url, sync_agent_key, eSSL host/credentials
echo    2. Download nssm.exe from https://nssm.cc/download
echo       ^- Place nssm.exe inside %DIST_DIR%\
echo    3. Copy the entire  %DIST_DIR%\  folder to the customer server
echo    4. On the server, right-click install_service.bat ^> Run as Administrator
echo.
pause
endlocal
