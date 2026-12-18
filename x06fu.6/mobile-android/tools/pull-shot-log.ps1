param([string]$Serial = 'R5CX23H20SR')
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = New-Object System.Text.UTF8Encoding($false)
$OutputEncoding = [Console]::OutputEncoding
$project = Split-Path $PSScriptRoot -Parent
$adb = Join-Path $project '.tools/sdk/platform-tools/adb.exe'
$folder = Join-Path $project ('verification-a54/shot-log-' + (Get-Date -Format 'yyyyMMdd-HHmmss'))
New-Item -ItemType Directory -Force $folder | Out-Null
$encoding = New-Object System.Text.UTF8Encoding($false)
foreach ($name in @('shot-trace.jsonl','shot-trace.previous.jsonl','camera-diagnostics.log','camera-diagnostics.previous.log')) {
    $ErrorActionPreference = 'Continue'
    $lines = & $adb -s $Serial shell run-as com.swishai.mobile cat "files/$name" 2>$null
    $code = $LASTEXITCODE
    $ErrorActionPreference = 'Stop'
    if ($code -eq 0) { [IO.File]::WriteAllLines((Join-Path $folder $name), [string[]]$lines, $encoding) }
}
Write-Output "Saved: $folder"
