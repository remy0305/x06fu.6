$ErrorActionPreference = 'Stop'
$assetRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../app/src/main/assets'))
New-Item -ItemType Directory -Force $assetRoot | Out-Null
$target = Join-Path $assetRoot 'pose_landmarker_lite.task'
if (!(Test-Path -LiteralPath $target)) {
  & curl.exe --fail --location --silent --show-error --retry 3 --output "$target.part" 'https://storage.googleapis.com/mediapipe-models/pose_landmarker/pose_landmarker_lite/float16/1/pose_landmarker_lite.task'
  if ($LASTEXITCODE) { throw 'Pose model download failed' }
  Move-Item -LiteralPath "$target.part" -Destination $target
}
Get-FileHash -LiteralPath $target -Algorithm SHA256
if (!(Test-Path -LiteralPath (Join-Path $assetRoot 'basketball.onnx'))) {
  throw 'Export the user weights with tools/export_model.py first. No generic detector is substituted.'
}
