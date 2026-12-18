@echo off
chcp 65001 >nul
cd /d "%~dp0"
rem 用法：把一支影片或一個資料夾拖到這個檔案上；不拖則跑 x06fu.6\進球 全部影片。
rem 需要 tools\replay\.venv（已有 onnxruntime、opencv）與 mobile-android\.tools\jdk。
if "%~1"=="" (
  ".venv\Scripts\python.exe" run_strict.py "%~dp0..\..\..\..\進球" 8
) else (
  ".venv\Scripts\python.exe" run_strict.py "%~1" 8 %2
)
pause
