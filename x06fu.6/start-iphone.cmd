@echo off
setlocal
cd /d "%~dp0"
where node.exe >nul 2>nul || (echo Please install Node.js 24 or newer. & pause & exit /b 1)
if not exist "mobile-expo\node_modules\expo\bin\cli" (
  pushd mobile-expo
  call npm.cmd ci
  if errorlevel 1 (popd & pause & exit /b 1)
  popd
)
if not exist "BE\.venv311\Scripts\python.exe" (
  py -3.11 -m venv BE\.venv311
  if errorlevel 1 (echo Please install Python 3.11. & pause & exit /b 1)
)
"BE\.venv311\Scripts\python.exe" -c "import fastapi, uvicorn, ultralytics, mediapipe, lap, multipart" >nul 2>nul
if errorlevel 1 (
  "BE\.venv311\Scripts\python.exe" -m pip install -r BE\requirements-runtime.txt
  if errorlevel 1 (pause & exit /b 1)
)
"BE\.venv311\Scripts\python.exe" start_iphone.py
if errorlevel 1 pause
