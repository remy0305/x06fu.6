@echo off
cd /d "%~dp0"
start "" /b ".venv\Scripts\python.exe" run_replay.py 15 tiles "" replay-tiles.jar 640
".venv\Scripts\python.exe" run_replay.py 30 tiles "" replay-tiles.jar 640
