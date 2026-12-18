$ErrorActionPreference='Stop'
$taskRoot=(Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$taskSdk=(Resolve-Path (Join-Path $taskRoot '../mobile-android/.tools/sdk')).Path
$env:JAVA_HOME=(Resolve-Path (Join-Path $taskRoot '../mobile-android/.tools/jdk')).Path
$taskTools=Join-Path $taskSdk 'build-tools/37.0.0'
$taskAndroidJar=Join-Path $taskSdk 'platforms/android-37.0/android.jar'
$taskOutput=Join-Path $PSScriptRoot 'build'
$taskClasses=Join-Path $taskOutput 'classes'
$taskDex=Join-Path $taskOutput 'dex'
New-Item -ItemType Directory -Force -Path $taskClasses,$taskDex | Out-Null
& (Join-Path $env:JAVA_HOME 'bin/javac.exe') -encoding UTF-8 -source 8 -target 8 -classpath $taskAndroidJar -d $taskClasses (Join-Path $PSScriptRoot 'src/com/swishai/qa/ExpoDeviceChecks.java')
if($LASTEXITCODE){exit $LASTEXITCODE}
& (Join-Path $taskTools 'd8.bat') --min-api 26 --lib $taskAndroidJar --output $taskDex (Join-Path $taskClasses 'com/swishai/qa/ExpoDeviceChecks.class')
if($LASTEXITCODE){exit $LASTEXITCODE}
& (Join-Path $taskTools 'aapt2.exe') link -I $taskAndroidJar --manifest (Join-Path $PSScriptRoot 'AndroidManifest.xml') -o (Join-Path $taskOutput 'base.apk')
if($LASTEXITCODE){exit $LASTEXITCODE}
& (Join-Path $env:JAVA_HOME 'bin/jar.exe') uf (Join-Path $taskOutput 'base.apk') -C $taskDex classes.dex
if($LASTEXITCODE){exit $LASTEXITCODE}
& (Join-Path $taskTools 'zipalign.exe') -f 4 (Join-Path $taskOutput 'base.apk') (Join-Path $taskOutput 'aligned.apk')
if($LASTEXITCODE){exit $LASTEXITCODE}
& (Join-Path $taskTools 'apksigner.bat') sign --ks (Join-Path $taskRoot 'android/app/debug.keystore') --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out (Join-Path $taskOutput 'expo-device-checks.apk') (Join-Path $taskOutput 'aligned.apk')
if($LASTEXITCODE){exit $LASTEXITCODE}
Write-Output 'Test-only APK ready. It can inspect and clean only ExpoQA1020_A/B fixtures in the Expo app.'
