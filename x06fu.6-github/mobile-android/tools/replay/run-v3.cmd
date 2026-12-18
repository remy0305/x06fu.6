@echo off
cd /d "%~dp0"
".venv\Scripts\python.exe" run_replay.py 8 v3 "" replay-v3.jar > results-v3.log 2>&1
