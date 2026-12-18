@echo off
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0tools\pull-shot-log.ps1"
echo.
echo Finished. You can close this window.
