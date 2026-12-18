@echo off
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-install-1.12.2.ps1"
echo.
echo Finished. You can close this window.
pause
