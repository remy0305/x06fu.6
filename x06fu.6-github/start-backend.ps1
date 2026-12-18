$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot 'BE')
& .\.venv311\Scripts\python.exe -m uvicorn app:app --host 0.0.0.0 --port 8000
