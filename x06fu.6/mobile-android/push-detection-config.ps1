# 把 mobile-android\detection-override.properties 推到手機，覆寫 App 內建參數（不用重裝）。
# 推完後在 App 結束目前這輪、重新進入訓練畫面即生效。要恢復預設：執行時加 -Remove。
param([switch]$Remove)
Set-Location $PSScriptRoot
$adb = Join-Path $PSScriptRoot '.tools/sdk/platform-tools/adb.exe'
$target = '/sdcard/Android/data/com.swishai.mobile/files/detection.properties'
if ($Remove) { & $adb shell rm -f $target; "已移除手機上的覆寫檔，App 會用內建預設值。"; exit }
if (-not (Test-Path 'detection-override.properties')) { "找不到 detection-override.properties（請先建立，只寫要改的參數）"; exit 1 }
& $adb shell mkdir -p /sdcard/Android/data/com.swishai.mobile/files
& $adb push 'detection-override.properties' $target
& $adb shell cat $target
