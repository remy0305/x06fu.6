# SwishAI 1.5.0 球場出手點版本驗證

更新日期：2026-10-20。此版本已覆蓋安裝至 Samsung A54（SM-A5460，Android 16），保留既有 App 資料。使用者目前優先原生 APK，Expo 遷移暫緩。

## 交付與保留版本

- 新版：`dist/SwishAI-Android-Court-1.5.0.apk`，versionCode 20，102,100,104 bytes。
- SHA256：`123D71058F15E4EF1B1C14BA237D73371FC2CB58D04B7EB10BBBAE7A3552E969`。
- 原海島版：`dist/SwishAI-Android-Island-1.4.0.apk` 保留，原 Android 專案保留。
- Expo 遷移須使用獨立目錄，不覆寫 Android 原始碼或上述版本 APK。

## 新功能

固定手機後，以四個禁區地面角點校正 FIBA 4.90 × 5.80 公尺矩形。以出手前的穩定腳部位置推算球場出手點，保存每球原始判定並可查看每輪與每日球場圖。腳部不清楚、多人、缺少可靠出手時間或未校正時，保留位置未知，不補造座標。暫停清除腳部暫存；旋轉或重綁相機後須重新校正。

## 已完成的檢查

- 186 項 JVM 測試通過，0 失敗，包含透視投影、無效校正、出手前腳部穩定性、缺少資料及既有分析回歸。證據見 `unit-results/`。
- `testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug` 成功，見 `build.log`。
- Android lint：0 errors、12 warnings，見 `lint-results.txt`。
- APK 簽章與 16 KB zipalign 檢查通過，見 `apk-signature.txt`、`apk-alignment.txt`。
- 本版 13 項實機測試全部通過，0 失敗：8 項資料庫測試、1 項帶統計影片編碼／解碼測試、4 項畫面操作測試。見 `device-tests.txt`。
- 實機已驗證 schema 1／2 升級、計數與座標交易回滾、垃圾桶還原與 30 天到期、校正先於訓練且可略過、達標後繼續、暫停計時但持續錄影、旋轉與背景儲存、畫面上的編輯／刪除／還原以及球員／歷史／比較入口。
- `island-*.png` 與 `island-training-verification.mp4` 為本版測試建立的畫面與影片證據；測試只清理自己新增的球員、紀錄及影片，既有使用者紀錄不清空。測試成績是測試資料，不是真實投籃表現。
- 新舊 APK 雜湊再次核對不變；1.4.0 安裝檔仍保留。
- 另外 4 項相機生命週期實機測試全部通過，見 `camera-tests.txt`：反覆開始／暫停、背景儲存、橫直式切換、重建後的骨架設定，以及開關姿勢推論時的即時球追蹤狀態。合計本版 17 項實機測試通過。

## 尚待驗證

尚未在真實球場量測定位誤差或以人工真值評估本版投籃辨識準確率；校正入口與略過流程通過不代表四角實地校正準確。沒有自動偵測手機移動，也沒有鏡頭畸變校正；移動手機後必須重新校正。此功能不保證公尺級定位精度或 AI 判定準確率。提示音觸發流程有測試，未以麥克風測量實際音量。

投影原理參考 [OpenCV homography](https://docs.opencv.org/4.x/d9/dab/tutorial_homography.html)，場地尺寸參考 [FIBA 2024 官方規則](https://assets.fiba.basketball/image/upload/documents-corporate-fiba-official-rules-2024-v10a.pdf)。
