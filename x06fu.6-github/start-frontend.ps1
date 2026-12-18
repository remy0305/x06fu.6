$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot 'FE')
& npm.cmd run dev -- --host 0.0.0.0
