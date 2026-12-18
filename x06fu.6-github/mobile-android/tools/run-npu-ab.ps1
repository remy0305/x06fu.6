$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$adb=Join-Path (Get-Location) '.tools/sdk/platform-tools/adb.exe'
$log=Join-Path (Get-Location) 'verification-a54/npu-ab-run.log'
Start-Transcript -Path $log -Force
try {
  & "$PSScriptRoot/build-format-ab.ps1"
  & $adb -s R5CX23H20SR install -r -t dist/SwishAI-format-ab-test.apk
  if($LASTEXITCODE){throw 'test apk install failed'}
  & $adb -s R5CX23H20SR logcat -c
  & $adb -s R5CX23H20SR shell am instrument -w -e class com.swishai.mobile.ModelFormatBenchmarkTest -e backends ONNX_CPU4,ONNX_INT8_CPU4,ONNX_INT8_NNAPI,ONNX_INT8_NNAPI_NOCPU,ONNX_NNAPI,NCNN_CPU4_FP16 com.swishai.mobile.test/androidx.test.runner.AndroidJUnitRunner
  & "$PSScriptRoot/pull-format-ab.ps1" -Run npu
  & $adb -s R5CX23H20SR logcat -d -s ORT onnxruntime | Select-Object -Last 200 | Out-File -Encoding utf8 verification-a54/model-format-ab/npu-ort-logcat.txt
  Write-Output 'NPU-AB DONE'
} catch { Write-Output "NPU-AB FAILED: $_" } finally { Stop-Transcript }
