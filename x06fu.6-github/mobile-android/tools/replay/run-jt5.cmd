@echo off
cd /d "%~dp0"
start "" /b ".venv\Scripts\python.exe" run_jt5.py 0.0625
".venv\Scripts\python.exe" run_jt5.py 0
