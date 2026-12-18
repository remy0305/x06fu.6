@echo off
cd /d "%~dp0mobile-expo"
echo Enter your Expo account (username or email) and password.
node node_modules\expo\bin\cli login
node node_modules\expo\bin\cli whoami
pause
