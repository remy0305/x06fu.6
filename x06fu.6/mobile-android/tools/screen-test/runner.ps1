# Whitelisted runner for the screen test: adb commands, full-screen video playback, DB pull.
# Requests are JSON files in .\queue\*.req ; results are written to .\queue\<id>.out
$ErrorActionPreference = 'Continue'
Set-Location $PSScriptRoot
$android = Resolve-Path "$PSScriptRoot\..\.."
$adb = Join-Path $android '.tools\sdk\platform-tools\adb.exe'
$videos = Resolve-Path "$PSScriptRoot\..\..\..\..\進球"
$ffplay = (Get-Command ffplay -ErrorAction SilentlyContinue).Source
if (-not $ffplay) { $ffplay = (Get-ChildItem "$env:USERPROFILE\ffmpeg" -Recurse -Filter ffplay.exe -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
"runner started $(Get-Date -Format s) ffplay=$ffplay adb=$adb" | Out-File -Encoding utf8 queue\runner-status.txt
$deadline = (Get-Date).AddHours(4)
while ((Get-Date) -lt $deadline) {
  foreach ($f in (Get-ChildItem queue -Filter *.req | Sort-Object Name)) {
    $req = Get-Content $f.FullName -Raw -Encoding UTF8 | ConvertFrom-Json
    $out = Join-Path 'queue' ($req.id + '.out')
    Rename-Item $f.FullName ($f.FullName + '.taken')
    try {
      switch ($req.type) {
        'adb'  { $r = & $adb @($req.args) 2>&1 | Out-String; $r | Out-File -Encoding utf8 $out }
        'screencap' { cmd /c "`"$adb`" exec-out screencap -p > `"$PSScriptRoot\queue\$($req.id).png`""; 'ok' | Out-File -Encoding utf8 $out }
        'pulldb' { cmd /c "`"$adb`" exec-out run-as com.swishai.mobile cat databases/training.db > `"$PSScriptRoot\queue\$($req.id).db`""; 'ok' | Out-File -Encoding utf8 $out }
        'play' {
          $file = Join-Path $videos $req.file
          if (-not (Test-Path -LiteralPath $file)) { 'missing' | Out-File -Encoding utf8 $out; break }
          cmd /c "`"$adb`" exec-out run-as com.swishai.mobile cat databases/training.db > `"$PSScriptRoot\queue\$($req.id)-pre.db`""
          $t0 = Get-Date
          $p = Start-Process -FilePath $ffplay -ArgumentList @('-hide_banner','-loglevel','error','-fs','-autoexit','-an','-left','0','-top','0',"`"$file`"") -PassThru
          $k = 0
          while (-not $p.HasExited) {
            Start-Sleep -Seconds 5; $k++
            if (-not $p.HasExited) { cmd /c "`"$adb`" exec-out screencap -p > `"$PSScriptRoot\queue\$($req.id)-mid$('{0:D3}' -f $k).png`"" }
          }
          Start-Sleep -Seconds 4
          cmd /c "`"$adb`" exec-out run-as com.swishai.mobile cat databases/training.db > `"$PSScriptRoot\queue\$($req.id)-post.db`""
          "played $([int]((Get-Date)-$t0).TotalSeconds)s exit=$($p.ExitCode)" | Out-File -Encoding utf8 $out
        }
        'stop' { 'bye' | Out-File -Encoding utf8 $out; exit 0 }
        default { 'refused' | Out-File -Encoding utf8 $out }
      }
    } catch { "error $_" | Out-File -Encoding utf8 $out }
  }
  Start-Sleep -Milliseconds 400
}
