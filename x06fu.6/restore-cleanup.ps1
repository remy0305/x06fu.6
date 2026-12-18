param([ValidateSet('SwishAI','OldAnalysisEnvironment')] [string]$Item = 'SwishAI')
$ErrorActionPreference = 'Stop'
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..')).TrimEnd('\')
$backupRoot = 'C:\Users\<user>\Desktop\SwishAI-recovery-20261004'
$relative = if ($Item -eq 'SwishAI') { 'x06fu.6\BE\.venv' } else { 'basketball-shot-analysis-main\.venv-backup-20261003' }
$source = [IO.Path]::GetFullPath((Join-Path $backupRoot $relative))
$destination = [IO.Path]::GetFullPath((Join-Path $workspace $relative))
if (!$source.StartsWith($backupRoot+'\',[StringComparison]::OrdinalIgnoreCase) -or !$destination.StartsWith($workspace+'\',[StringComparison]::OrdinalIgnoreCase)) { throw 'Restore path escaped expected roots' }
if (Test-Path -LiteralPath $destination) { throw 'Destination exists; refusing to overwrite' }
$manifest = Get-Content -LiteralPath (Join-Path $backupRoot 'manifest.json') -Encoding UTF8 -Raw | ConvertFrom-Json
$record = $manifest | Where-Object { $_.Original -eq $destination }
if (!$record -or !$record.Deleted) { throw 'Verified backup record not found' }
foreach ($entry in $record.Hashes) {
  $file = [IO.Path]::GetFullPath((Join-Path $source $entry.Path))
  if (!$file.StartsWith($source+'\',[StringComparison]::OrdinalIgnoreCase)) { throw 'Invalid backup member path' }
  if ((Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $entry.SHA256) { throw 'Backup content changed; refusing restore' }
}
& robocopy.exe $source $destination /E /COPY:DAT /DCOPY:DAT /R:1 /W:1 /NFL /NDL /NJH /NJS /NP
if ($LASTEXITCODE -ge 8) { throw 'Restore failed' }
Write-Output "Restored: $destination"
