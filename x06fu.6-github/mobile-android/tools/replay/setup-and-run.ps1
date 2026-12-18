# Offline accuracy replay for x06fu.6 (same model + same Java judging code as the phone).
$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot
Start-Transcript -Path "$PSScriptRoot\setup-and-run.log" -Append | Out-Null
$py = Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
if (-not (Test-Path $py)) {
  & 'C:\Users\<user>\Desktop\x06fu.6\basketball-shot-analysis-main\.python311\python.exe' -m venv "$PSScriptRoot\.venv"
}
& $py -c "import onnxruntime, cv2, numpy" 2>$null
if ($LASTEXITCODE) { & $py -m pip install --disable-pip-version-check onnxruntime==1.23.2 opencv-python-headless numpy }
& $py -c "import onnxruntime, cv2, numpy; print('ENV_OK', onnxruntime.__version__, cv2.__version__)"
$fps = if ($args.Count -ge 1) { $args[0] } else { '8' }
$tag = if ($args.Count -ge 2) { $args[1] } else { 'baseline-1.5.1' }
& $py "$PSScriptRoot\run_replay.py" $fps $tag
"RUN_EXIT=$LASTEXITCODE"
Stop-Transcript | Out-Null
