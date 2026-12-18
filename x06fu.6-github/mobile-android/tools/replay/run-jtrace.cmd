@echo off
chcp 65001 >nul
cd /d "%~dp0"
start "" /b ".venv\Scripts\python.exe" run_replay2.py 8 jt2 two_score replay2t.jar 640 0.0625
".venv\Scripts\python.exe" run_replay2.py 8 jt2 two_score replay2t.jar 640 0 > jtrace.log 2>&1
".venv\Scripts\python.exe" run_replay2.py 8 jt2 視角3_位子4 replay2t.jar 640 0 >> jtrace.log 2>&1
