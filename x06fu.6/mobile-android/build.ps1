$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$env:JAVA_HOME = Join-Path $PSScriptRoot '.tools/jdk'
$env:ANDROID_HOME = Join-Path $PSScriptRoot '.tools/sdk'
$env:GRADLE_USER_HOME = Join-Path $PSScriptRoot '.tools/gradle-home'
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
& "$PSScriptRoot/tools/build-live-ncnn-native.ps1"
& "$PSScriptRoot/tools/build-format-ab-native.ps1"
$ErrorActionPreference = 'Continue'
& '.\.tools\gradle-8.9\bin\gradle.bat' --no-daemon --console=plain testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug
$ErrorActionPreference = 'Stop'
if ($LASTEXITCODE) { throw 'Android build failed. See Gradle output.' }
New-Item -ItemType Directory -Force 'dist' | Out-Null
Copy-Item 'app/build/outputs/apk/debug/app-debug.apk' 'dist/SwishAI-Android-debug.apk' -Force
Copy-Item 'app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk' 'dist/SwishAI-Android-test.apk' -Force
Get-FileHash 'dist/SwishAI-Android-debug.apk' -Algorithm SHA256
