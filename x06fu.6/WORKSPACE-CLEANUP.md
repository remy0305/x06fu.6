                                    # 工作目錄盤點與安全清理

日期：2026-10-04。範圍僅為 `C:\Users\<user>\Desktop\x06fu.6`。没有刪除工作目錄外的任何既有專案。

## 目前必要路徑

| 路徑 | 用途 |
|---|---|
| `x06fu.6/FE` | 原電腦網頁、分析中預覽、影片與 JSON 下載 |
| `x06fu.6/BE`、`BE/.venv311` | 原分析 API、YOLO、MediaPipe、H.264 輸出 |
| `x06fu.6/train-4` | 使用者原權重、訓練設定、結果與驗證標註圖；全部保留 |
| `x06fu.6/mobile-android` | Android 原生 App、工具、APK、ONNX 和 Pose 模型 |
| `mobile-android/app/src/main/assets/pose_landmarker_lite.task` | 手機與電腦共同使用的 Pose 模型，不可刪除 |
| `x06fu.6/diagnostics`、`BE/uploads`、`BE/processed` | 原始影片、偵測資料、分析輸出與紀錄；全部保留 |
| `basketball-shot-analysis-main/.python311` | SwishAI `.venv311/pyvenv.cfg` 的 Python 基底，確實有跨專案依賴 |
| 根目錄 `.audit`、`verify_projects.py`、`verify_services.py` | 之前六個專案的原始影片及驗證來源，仍有跨專案路徑 |

FFmpeg 已從本機既有套件複製到 `BE/tools/ffmpeg.exe`；SwishAI 不需要依赖另一專案的 FFmpeg 路徑。

## 實際已刪除

刪除前檢查啟動腳本、程式及設定引用。下列均為已被取代的開發環境，不是模型／資料集／訓練結果。每個檔案先複製到外部備份、核對 SHA256，一致後才刪除來源。

| 原始位置 | 原因 | 備份位置 |
|---|---|---|
| `x06fu.6/BE/.venv` | Python 3.14 舊環境；目前啟動腳本和測試使用 `.venv311` | `C:\Users\<user>\Desktop\SwishAI-recovery-20261004\x06fu.6\BE\.venv` |
| `basketball-shot-analysis-main/.venv-backup-20261003` | 已被該專案目前 `.venv` 取代的舊環境副本；其中 Notebook 經 wheel RECORD 確認為 Matplotlib 自带測試檔 | `C:\Users\<user>\Desktop\SwishAI-recovery-20261004\basketball-shot-analysis-main\.venv-backup-20261003` |

共 51,172 個檔案、3,022,195,625 bytes。逐檔清單與 SHA256 位於外部備份的 `manifest.json`；摘要：[cleanup-results.json](cleanup-results.json)。

可還原而不覆蓋目前環境：在 SwishAI 目錄執行 `./restore-cleanup.ps1 -Item SwishAI` 或 `./restore-cleanup.ps1 -Item OldAnalysisEnvironment`。腳本會先核對備份雜湊；目的地存在時拒絕覆蓋。

## 保留待確認的主要專案

沒有把任何一個完整主要專案判定為可刪除。下列均有不同功能、原模型或驗證資料；不能僅因目前以 SwishAI 為主就確認你不再使用。

| 專案 | 保留理由 |
|---|---|
| `Basketball-Shot-Detection-main` | 不同 YOLOv8 計數實作，原權重與影片；根目錄驗證工具仍引用 |
| `basketball-shot-analysis-main` | 姿勢／雙影片比較，且 Python 3.11 基底仍被 SwishAI 使用 |
| `AI-basketball-analysis-master` | TensorFlow／BODY_25 的獨立實作及原模型，不是 SwishAI 舊版本 |
| `shot-tracker-main` | RF-DETR／Keypoint 的獨立實作、紀錄與測試，不是重複下載 |
| `heat-check-master` | 獨立 Expo／API／shared workspace；不是 SwishAI 既有手機子架構，包含不同模型與登入功能 |

這些保留項目不阻塞 SwishAI 手機版。若未來決定封存某整個專案，需先處理 `.python311` 與根目錄驗證工具的引用，以及另行完整備份資料資產。

## 再次盤點結果（2026-10-04）

再次檢查目前目錄、啟動腳本、`pyvenv.cfg`、後端模型與 FFmpeg 路徑、Android 模型設定／轉換工具及根目錄驗證腳本。沒有新增可確認不再使用的完整專案或重複專案，所以本次沒有新增刪除項目。

- `start-backend.ps1` 使用 `BE/.venv311`，其 Python 基底仍位於另一專案 `.python311`；不可整個移除 `basketball-shot-analysis-main`。
- 電腦模型預設 `train-4/weights/best.pt`（可由 `SWISHAI_MODEL_PATH` 覆寫）；手機模型為 `mobile-android/app/src/main/assets/basketball.onnx`，由該權重轉換。兩端共用同處的 Pose task，FFmpeg 則為 `BE/tools/ffmpeg.exe`。
- `mobile-android/.tools` 是目前建置使用的 JDK／SDK／Gradle，不是廢棄測試專案；`app/src/test` 與 `androidTest` 是現行驗證，不移除。
- `AI-basketball-analysis-master` 和 `heat-check-master` 外層只有 README，內層是實際程式。名稱重複是解壓目錄層次，不代表兩份專案。
- `shot-tracker-main/.venv` 和 `.venv-models` 均由 `verify_services.py` 的不同模式使用，不能僅因有兩個環境就刪除。
- 根目錄 `verify_projects.py`、`verify_services.py` 仍引用其他專案。此次發現 `verify_services.py` 的 SwishAI 環境與「模型缺失」假設過時，已改成 `.venv311` 並依實際模型就緒狀態檢查 API。這也修正先前清理紀錄中「沒有引用」的過度表述：主啟動已切換，但舊驗證工具當時尚有過時引用。

已刪除兩個旧環境的外部備份與 `manifest.json` 仍存在，原位置及理由見上表。其餘專案、模型、資料、影片及訓練成果全部保留。若只想保留 SwishAI，需先決定是否封存其餘獨立功能；目前盤點本身不能證明它們不再需要。
