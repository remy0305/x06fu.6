param([string]$Run = 'fp32')
$ErrorActionPreference='Stop'
Set-Location (Split-Path $PSScriptRoot -Parent)
$adb=Join-Path (Get-Location) '.tools/sdk/platform-tools/adb.exe'
$folder=Join-Path (Get-Location) 'verification-a54/model-format-ab'
$utf8=New-Object System.Text.UTF8Encoding($false)
foreach($pair in @(@('model-format-ab.jsonl','results'),@('model-format-ab-frames.jsonl','frames'))) {
    $lines=& $adb -s R5CX23H20SR shell run-as com.swishai.mobile cat "files/$($pair[0])"
    if($LASTEXITCODE){throw 'Unable to read device results'}
    [IO.File]::WriteAllLines((Join-Path $folder "$Run-$($pair[1]).jsonl"),[string[]]$lines,$utf8)
}
$logs=& $adb -s R5CX23H20SR logcat -d -s SwishAI-AB
[IO.File]::WriteAllLines((Join-Path $folder "$Run-logcat.txt"),[string[]]$logs,$utf8)
$thermal=& $adb -s R5CX23H20SR shell dumpsys thermalservice
[IO.File]::WriteAllLines((Join-Path $folder "$Run-thermal.txt"),[string[]]$thermal,$utf8)
Write-Output "Saved $Run results and per-frame detections."
