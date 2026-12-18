$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot
Start-Transcript -Path "$PSScriptRoot\judge-run.log" -Append | Out-Null
$py = Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
& $py -c "import mediapipe" 2>$null
if ($LASTEXITCODE) { & $py -m pip install --disable-pip-version-check mediapipe==0.10.21 }
& $py -c "import mediapipe, onnxruntime; print('ENV_OK', mediapipe.__version__)"
Start-Process -FilePath $py -ArgumentList @("$PSScriptRoot\run_replay2.py",'8','judge','ALL','replay2.jar','640','0') -NoNewWindow
& $py "$PSScriptRoot\run_replay2.py" 8 judge 'ALL' replay2.jar 640 0.0625
"RUN_EXIT=$LASTEXITCODE"
Stop-Transcript | Out-Null
