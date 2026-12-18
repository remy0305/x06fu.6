$ErrorActionPreference = 'Stop'
$workspace = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..')).TrimEnd('\')
$backup = 'C:\Users\<user>\Desktop\SwishAI-recovery-20261004'
$targets = @(
  @{ Relative = 'x06fu.6\BE\.venv'; Reason = 'Obsolete Python 3.14 environment replaced by BE/.venv311; no active launch references.' },
  @{ Relative = 'basketball-shot-analysis-main\.venv-backup-20261003'; Reason = 'Obsolete environment backup replaced by the current .venv; no active launch references.' }
)
New-Item -ItemType Directory -Force $backup | Out-Null
$records = @()
$manifest = Join-Path $backup 'manifest.json'
if (Test-Path -LiteralPath $manifest) {
  $parsedRecords = Get-Content -LiteralPath $manifest -Encoding UTF8 -Raw | ConvertFrom-Json
  foreach ($savedRecord in $parsedRecords) { $records += $savedRecord }
}
foreach ($entry in $targets) {
  $source = [IO.Path]::GetFullPath((Join-Path $workspace $entry.Relative))
  if (!$source.StartsWith($workspace + '\', [StringComparison]::OrdinalIgnoreCase)) { throw 'Target escaped workspace' }
  if (!(Test-Path -LiteralPath $source)) { continue }
  if ((Get-Item -LiteralPath $source).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Refusing linked target' }
  $files = @(Get-ChildItem -LiteralPath $source -Recurse -File -Force)
  $protected = @($files | Where-Object { $_.Extension -in '.pt','.onnx','.mp4','.mov','.avi','.ipynb' })
  # This notebook is a Matplotlib wheel's shipped UI test, not user training data.
  $matplotlibRecord = @(Get-ChildItem -LiteralPath (Join-Path $source 'Lib\site-packages') -Directory -Filter 'matplotlib-*.dist-info' -ErrorAction SilentlyContinue | ForEach-Object { Get-Content -LiteralPath (Join-Path $_.FullName 'RECORD') -ErrorAction SilentlyContinue })
  if ($matplotlibRecord | Where-Object { $_.StartsWith('matplotlib/backends/web_backend/nbagg_uat.ipynb,') }) {
    $protected = @($protected | Where-Object { $_.FullName.Substring($source.Length+1) -ne 'Lib\site-packages\matplotlib\backends\web_backend\nbagg_uat.ipynb' })
  }
  if ($protected.Count) {
    $records += [pscustomobject]@{ Original = $source; Backup = $null; Reason = 'Retained: protected model/video/notebook assets found; provenance not confirmed.'; Files = $files.Count; Bytes = ($files | Measure-Object Length -Sum).Sum; Deleted = $false; ProtectedPaths = @($protected | Select-Object -ExpandProperty FullName) }
    continue
  }
  $destination = Join-Path $backup $entry.Relative
  if (Test-Path -LiteralPath $destination) { throw "Backup already exists; inspect before retry: $destination" }
  New-Item -ItemType Directory -Force $destination | Out-Null
  & robocopy.exe $source $destination /E /COPY:DAT /DCOPY:DAT /R:1 /W:1 /NFL /NDL /NJH /NJS /NP
  if ($LASTEXITCODE -ge 8) { throw 'Backup copy failed; source preserved' }
  $hashes = @()
  foreach ($file in $files) {
    $relative = $file.FullName.Substring($source.Length+1)
    $copied = Join-Path $destination $relative
    $originalHash = (Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash
    $backupHash = (Get-FileHash -LiteralPath $copied -Algorithm SHA256).Hash
    if ($originalHash -ne $backupHash) { throw "Backup mismatch: $relative; source preserved" }
    $hashes += @{ Path = $relative; Bytes = $file.Length; SHA256 = $originalHash }
  }
  $record = [pscustomobject]@{ Original = $source; Backup = $destination; Reason = $entry.Reason; Files = $files.Count; Bytes = ($files | Measure-Object Length -Sum).Sum; Hashes = $hashes; Deleted = $false }
  $records += $record
  $records | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $backup 'manifest.json') -Encoding UTF8
  # Absolute checked path and verified complete backup precede recursive deletion.
  Remove-Item -LiteralPath $source -Recurse -Force
  $record.Deleted = $true
  $records | ConvertTo-Json -Depth 6 | Set-Content -LiteralPath (Join-Path $backup 'manifest.json') -Encoding UTF8
}
$records | Select-Object Original,Backup,Reason,Files,Bytes,Deleted,ProtectedPaths | ConvertTo-Json -Depth 4 | Set-Content -LiteralPath (Join-Path $PSScriptRoot 'cleanup-results.json') -Encoding UTF8
$records | Select-Object Original,Backup,Files,Bytes,Deleted | Format-Table
