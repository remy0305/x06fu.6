@echo off
chcp 65001 >nul
cd /d "%~dp0"
start "" /b ".venv\Scripts\python.exe" run_replay2.py 8 jt4 ALL replay2v.jar 640 0.0625
".venv\Scripts\python.exe" run_replay2.py 8 jt4 ALL replay2v.jar 640 0 > jt4.log 2>&1
