$ErrorActionPreference = 'Stop'
$root = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
$toolRoot = Join-Path $root '.tools'
New-Item -ItemType Directory -Force $toolRoot | Out-Null
function Fetch($url, $path) {
  if (!(Test-Path $path)) { & curl.exe --fail --location --retry 3 --connect-timeout 30 --output $path $url; if ($LASTEXITCODE) { throw "Download failed: $url" } }
}
if (!(Test-Path "$toolRoot/jdk")) {
  Fetch 'https://api.adoptium.net/v3/binary/latest/17/ga/windows/x64/jdk/hotspot/normal/eclipse' "$toolRoot/jdk.zip"
  Expand-Archive -LiteralPath "$toolRoot/jdk.zip" -DestinationPath "$toolRoot/jdk-unpack" -Force
  $jdkFolder = Get-ChildItem "$toolRoot/jdk-unpack" -Directory | Select-Object -First 1
  Move-Item -LiteralPath $jdkFolder.FullName -Destination "$toolRoot/jdk"
}
$env:JAVA_HOME = "$toolRoot/jdk"
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
$env:ANDROID_HOME = "$toolRoot/sdk"
if (!(Test-Path "$toolRoot/sdk/cmdline-tools/latest/bin/sdkmanager.bat")) {
  Fetch 'https://dl.google.com/android/repository/commandlinetools-win-13114758_latest.zip' "$toolRoot/sdk-tools.zip"
  Expand-Archive -LiteralPath "$toolRoot/sdk-tools.zip" -DestinationPath "$toolRoot/sdk-unpack" -Force
  New-Item -ItemType Directory -Force "$toolRoot/sdk/cmdline-tools" | Out-Null
  Move-Item -LiteralPath "$toolRoot/sdk-unpack/cmdline-tools" -Destination "$toolRoot/sdk/cmdline-tools/latest"
}
if (!(Test-Path "$toolRoot/gradle-8.9/bin/gradle.bat")) {
  Fetch 'https://services.gradle.org/distributions/gradle-8.9-bin.zip' "$toolRoot/gradle.zip"
  Expand-Archive -LiteralPath "$toolRoot/gradle.zip" -DestinationPath $toolRoot -Force
}
1..100 | ForEach-Object { 'y' } | & "$toolRoot/sdk/cmdline-tools/latest/bin/sdkmanager.bat" --sdk_root=$env:ANDROID_HOME --licenses
if ($LASTEXITCODE) { throw 'SDK license setup failed' }
& "$toolRoot/sdk/cmdline-tools/latest/bin/sdkmanager.bat" --sdk_root=$env:ANDROID_HOME 'platform-tools' 'platforms;android-35' 'build-tools;35.0.0'
if ($LASTEXITCODE) { throw 'SDK installation failed' }
"sdk.dir=$($env:ANDROID_HOME.Replace('\','/'))" | Set-Content -Encoding ascii "$root/local.properties"
& "$toolRoot/sdk/platform-tools/adb.exe" devices
