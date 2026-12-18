@echo off
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-install-1.10.0-and-1.9.0.ps1"
echo.
echo Finished. You can close this window.
pause
