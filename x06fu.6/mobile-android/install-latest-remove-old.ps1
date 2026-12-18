# x06fu.6: install 1.11.0 as the main app (keeps data, DB backup first), then remove the side apps 1.9.0 and 1.8.0.
$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot
& "$PSScriptRoot/build-install-1.11.0.ps1"
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$out = Join-Path $PSScriptRoot "restore-run\$stamp-cleanup"; New-Item -ItemType Directory -Force $out | Out-Null
Start-Transcript -Path "$out\log.txt" | Out-Null
$adb = Join-Path $PSScriptRoot '.tools/sdk/platform-tools/adb.exe'
$main = (& $adb shell dumpsys package com.swishai.mobile | Select-String 'versionName=1.11.0')
if (-not $main) { "MAIN_NOT_1.11.0 -> side apps NOT removed"; "RESULT=STOPPED"; Stop-Transcript | Out-Null; exit 1 }
"== STEP remove side apps"
foreach ($p in 'com.swishai.mobile.v190','com.swishai.mobile.v180') { "uninstall $p"; & $adb uninstall $p }
"== STEP packages left"
& $adb shell pm list packages com.swishai
"RESULT=DONE"
Stop-Transcript | Out-Null
