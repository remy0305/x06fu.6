# x06fu.6: build restored 1.5.1 source, back up phone data, install (keeps data).
$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$out = Join-Path $PSScriptRoot "restore-run\$stamp"; New-Item -ItemType Directory -Force $out | Out-Null
Start-Transcript -Path "$out\log.txt" | Out-Null
$env:JAVA_HOME = Join-Path $PSScriptRoot '.tools/jdk'
$env:ANDROID_HOME = Join-Path $PSScriptRoot '.tools/sdk'
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.tools/gradle-home'
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
$adb = Join-Path $PSScriptRoot '.tools/sdk/platform-tools/adb.exe'
"== STEP native (CPU+GPU lanes)"
& "$PSScriptRoot/tools/build-live-ncnn-native.ps1"
"NATIVE_DONE"
"== STEP build"
& '.\.tools\gradle-8.9\bin\gradle.bat' --no-daemon --console=plain testDebugUnitTest assembleDebug
"GRADLE_EXIT=$LASTEXITCODE"
if ($LASTEXITCODE) { "RESULT=BUILD_FAILED"; Stop-Transcript | Out-Null; exit 1 }
Copy-Item 'app/build/outputs/apk/debug/app-debug.apk' "dist/x06fu.6-1.8.0.apk" -Force
(Get-FileHash 'dist/x06fu.6-1.8.0.apk' -Algorithm SHA256).Hash | Tee-Object "$out\apk-sha256.txt"
"== STEP devices"; & $adb devices -l
"== STEP installed version"; & $adb shell dumpsys package com.swishai.mobile | Select-String 'versionCode|versionName|lastUpdateTime'
"== STEP backup phone data"
& $adb shell run-as com.swishai.mobile ls -la databases files 2>&1
cmd /c "`"$adb`" exec-out run-as com.swishai.mobile cat databases/training.db > `"$out\training.db`""
foreach($x in "-wal","-shm"){ cmd /c "`"$adb`" exec-out run-as com.swishai.mobile cat databases/training.db$x > `"$out\training.db$x`"" }
"DB_BACKUP_BYTES=" + (Get-Item "$out\training.db").Length
if ((Get-Item "$out\training.db").Length -lt 1024) { "RESULT=BACKUP_FAILED_NOT_INSTALLING"; Stop-Transcript | Out-Null; exit 2 }
"== STEP install (-r keeps data)"
& $adb install -r 'dist/x06fu.6-1.8.0.apk'
"INSTALL_EXIT=$LASTEXITCODE"
& $adb shell dumpsys package com.swishai.mobile | Select-String 'versionCode|versionName|lastUpdateTime'
"RESULT=DONE"
Stop-Transcript | Out-Null
