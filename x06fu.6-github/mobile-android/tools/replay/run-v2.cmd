@echo off
cd /d "%~dp0"
".venv\Scripts\python.exe" run_replay.py 8 v2 "" replay-v2.jar > results-v2.log 2>&1
