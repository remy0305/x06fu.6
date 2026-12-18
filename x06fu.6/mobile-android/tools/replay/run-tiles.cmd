@echo off
cd /d "%~dp0"
".venv\Scripts\python.exe" run_replay.py 8 tiles "" replay-tiles.jar > results-tiles.log 2>&1
