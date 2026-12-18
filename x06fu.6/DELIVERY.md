# 交付：2026-10-04

電腦版保留原架構；新增原生 Android CameraX + ONNX Runtime + MediaPipe App。沒有重新訓練模型，也沒有使用付費雲端推論。

## 直接使用

- [手機測試 APK](mobile-android/dist/SwishAI-Android-debug.apk)：傳到 Galaxy A54 安裝，允許該來源安裝；啟動後按「開始」並允許相機。模型已內建，不需輸入 API 金鑰。
- 電腦版在 `x06fu.6` 開兩個 PowerShell：分別執行 `.\start-backend.ps1` 與 `.\start-frontend.ps1`，開啟 http://localhost:5173 。目前兩個服務已啟動。
- [中文完整操作說明](README.md)、[手機安裝／建置／操作](mobile-android/README.md)。

## 已完成

兩端均串接偵測框、信心分數、單球軌跡、投籃狀態／統計、左右手骨架、目前與出手瞬間角度及每次投籃紀錄。手肘為 0–180°，前臂仰角與初始球軌跡角度獨立計算；缺資料為「無法判定」，未套用標準角度區間。二維角度受拍攝方向影響，建議側面且肩、肘、腕清楚可見。

Android 使用本機推論、最新影格與獨立背景執行緒；提供解析度／分析頻率、實際 FPS／延遲、視覺化開關、前後鏡頭、相機生命週期、手機影片選取、JSON 和帶標記 MP4 的儲存／匯出流程。電腦網頁可看分析中畫面並下載影片及紀錄。输出影片為無聲；電腦完成片尾另加 5 秒統計，來源影片速度保留。

## 修改檔案

- 電腦：`BE/app.py`、`BE/analysis_overlay.py`、`BE/scoring.py`、`BE/requirements-runtime.txt`、`BE/tools/ffmpeg.exe`／`NOTICE.md`；`FE/src/App.jsx`、`FE/vite.config.js`。
- 手機：`mobile-android/app/src/main/java/com/swishai/mobile/` 的 `MainActivity`、`Detector`、`YoloDecoder`、`AnalysisEngine`、`OverlayView`、`VideoExporter`；Manifest、Gradle、模型 assets、建置／下載／轉換工具、JVM 和裝置測試。
- 驗證／文件：`test_overlay.py`、`test_scoring.py`、`verify_visualization.py`、`finalize_delivery.py`、各中文 README、`MOBILE-ASSESSMENT.md`、清理／還原腳本與清理紀錄。

## 驗證結果

- 37 項 Python、21 項 Android JVM 測試通過。既有偵測資料重播維持 5 投 1 中、8 投 3 中、最新前 8 秒 1 投 0 中。
- 實際 YOLO + MediaPipe 處理 15 秒影片為 2 投 1 中；取得一筆手肘 169.52°、前臂 65.62°、初始球軌跡 51.59°。這是演算法二維估計，沒有人工角度真值驗證。[實測紀錄](verification-visual-pose.json)、[畫面](verified-pose-detail.jpg)。
- 最新影片前 8 秒實際處理為 1 投 0 中；即時 JPEG 預覽、JSON、參數驗證、重複分析拒絕、左手／關閉開關／停止測試通過，H.264 輸出 30 FPS、390 影格（來源 240 + 片尾 150）。[報告](verification-visualization.json)。
- ONNX 320／480／640 三尺寸與原 PyTorch 模型數值比對通過；APK 內模型與已驗證 ONNX 完全相同。使用實際五個數字類別與既有經檢查映射，未假設 COCO 人物類別。
- 前端 lint／build、Python pip check、Android App／裝置測試 APK 建置、簽章驗證通過；Android Lint 無錯誤，仍有警告。APK 沒有 INTERNET 權限。[交付驗證](delivery-verification.json)、[APK SHA256](mobile-android/dist/SHA256.txt)。

## 清理結果

已先複製備份並逐檔比對 SHA256，再移除兩個被取代的環境，共 51,172 個檔案、3,022,195,625 bytes：

| 原位置 | 理由 | 備份位置（工作目錄外） |
|---|---|---|
| `x06fu.6/BE/.venv` | 舊 Python 3.14 環境，已改用 `.venv311` | `C:\Users\<user>\Desktop\SwishAI-recovery-20261004\x06fu.6\BE\.venv` |
| `basketball-shot-analysis-main/.venv-backup-20261003` | 已由現行 `.venv` 取代的環境備份 | `C:\Users\<user>\Desktop\SwishAI-recovery-20261004\basketball-shot-analysis-main\.venv-backup-20261003` |

沒有刪除完整專案、模型、資料集、原始影片、標註或訓練結果。其餘五個獨立專案用途不能安全確認，均保留；尤其 `.python311` 仍供目前電腦版使用。[盤點／保留理由／還原方式](WORKSPACE-CLEANUP.md)。清理後電腦服務與 Android 建置均重新驗證。

## 剩餘實機驗證

沒有連接手機或可用模擬器，故裝置測試 APK 只完成編譯、尚未執行。請在 A54 確認相機權限拒絕／恢復、前後鏡頭、直橫向／裁切／鏡像對齊、背景返回、影片選取與 MediaCodec 錄影／匯出、實際速度及發熱。沒有宣稱手機達到特定 FPS；多人遮擋與模型漏檢仍可能讓出手或角度無法判定。
