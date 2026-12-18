# x06fu.6: install 1.8.1 (keeps data, after DB backup) and the old 1.8.0 as a separate app "x06fu.6 (1.8.0)".
$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot
& "$PSScriptRoot/build-install-1.8.1.ps1"
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$out = Join-Path $PSScriptRoot "restore-run\$stamp-old"; New-Item -ItemType Directory -Force $out | Out-Null
Start-Transcript -Path "$out\log.txt" | Out-Null
$env:JAVA_HOME = Join-Path $PSScriptRoot '.tools/jdk'
$env:ANDROID_HOME = Join-Path $PSScriptRoot '.tools/sdk'
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.tools/gradle-home'
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
$adb = Join-Path $PSScriptRoot '.tools/sdk/platform-tools/adb.exe'
$main = 'app/src/main/java/com/swishai/mobile/MainActivity.java'
Copy-Item $main "$out\MainActivity-1.8.1.java" -Force
try {
  Copy-Item '_backup-1.8.0-before-1.8.1/java/com/swishai/mobile/MainActivity.java' $main -Force
  "== STEP build old 1.8.0"
  & '.\.tools\gradle-8.9\bin\gradle.bat' --no-daemon --console=plain -PoldBuild assembleDebug
  "GRADLE_EXIT=$LASTEXITCODE"
  if (-not $LASTEXITCODE) { Copy-Item 'app/build/outputs/apk/debug/app-debug.apk' 'dist/x06fu.6-1.8.0-side.apk' -Force }
} finally {
  Copy-Item "$out\MainActivity-1.8.1.java" $main -Force
  "RESTORED_1.8.1_SOURCE"
}
if (Test-Path 'dist/x06fu.6-1.8.0-side.apk') {
  "== STEP install old 1.8.0 as separate app"
  & $adb install -r 'dist/x06fu.6-1.8.0-side.apk'
  "INSTALL_EXIT=$LASTEXITCODE"
  & $adb shell pm list packages com.swishai
}
"RESULT=DONE"
Stop-Transcript | Out-Null
