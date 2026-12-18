$ErrorActionPreference = 'Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$env:JAVA_HOME = Join-Path (Get-Location) '.tools/jdk'
$env:ANDROID_HOME = Join-Path (Get-Location) '.tools/sdk'
$env:GRADLE_USER_HOME = Join-Path (Get-Location) '.tools/gradle-home'
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
& "$PSScriptRoot/build-format-ab-native.ps1"
$ErrorActionPreference = 'Continue'
& '.\.tools\gradle-8.9\bin\gradle.bat' --no-daemon --console=plain testDebugUnitTest assembleDebugAndroidTest
$ErrorActionPreference = 'Stop'
if ($LASTEXITCODE) { throw 'A/B test APK build failed' }
Copy-Item -LiteralPath app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk -Destination dist/SwishAI-format-ab-test.apk -Force
Get-FileHash dist/SwishAI-format-ab-test.apk -Algorithm SHA256
