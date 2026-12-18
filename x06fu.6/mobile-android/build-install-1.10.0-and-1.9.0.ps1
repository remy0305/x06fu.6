# x06fu.6: install 1.10.0 as the main app (keeps data, DB backup first), plus 1.9.0 as a separate app "x06fu.6 (1.9.0)".
$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot
& "$PSScriptRoot/build-install-1.10.0.ps1"
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$out = Join-Path $PSScriptRoot "restore-run\$stamp-v190side"; New-Item -ItemType Directory -Force $out | Out-Null
Start-Transcript -Path "$out\log.txt" | Out-Null
$env:JAVA_HOME = Join-Path $PSScriptRoot '.tools/jdk'
$env:ANDROID_HOME = Join-Path $PSScriptRoot '.tools/sdk'
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.tools/gradle-home'
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
$adb = Join-Path $PSScriptRoot '.tools/sdk/platform-tools/adb.exe'
$src = 'app/src/main/java/com/swishai/mobile'
$files = 'MainActivity.java','ShotReportActivity.java','TrainingStore.java'
foreach ($f in $files) { Copy-Item "$src/$f" "$out\$f.1.10.0" -Force }
try {
  foreach ($f in $files) { Copy-Item "_backup-1.9.0-before-1.10.0/$f" "$src/$f" -Force }
  "== STEP build 1.9.0 side app"
  & '.\.tools\gradle-8.9\bin\gradle.bat' --no-daemon --console=plain -Pv190Side assembleDebug
  "GRADLE_EXIT=$LASTEXITCODE"
  if (-not $LASTEXITCODE) { Copy-Item 'app/build/outputs/apk/debug/app-debug.apk' 'dist/x06fu.6-1.9.0-side.apk' -Force }
} finally {
  foreach ($f in $files) { Copy-Item "$out\$f.1.10.0" "$src/$f" -Force }
  "RESTORED_1.10.0_SOURCE"
}
if (Test-Path 'dist/x06fu.6-1.9.0-side.apk') {
  "== STEP install 1.9.0 as separate app"
  & $adb install -r 'dist/x06fu.6-1.9.0-side.apk'
  "INSTALL_EXIT=$LASTEXITCODE"
  & $adb shell pm list packages com.swishai
}
"RESULT=DONE"
Stop-Transcript | Out-Null
