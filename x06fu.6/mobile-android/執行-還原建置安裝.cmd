@echo off
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0restore-build-install.ps1"
echo.
echo Finished. You can close this window.
pause
