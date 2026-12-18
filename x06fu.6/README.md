# SwishAI 電腦影片與 Android 本機相機分析

> 目前優先原生 Android「投籃訓練」1.5.1；Expo 暫停處理，既有遷移目錄保留。原生舊 APK 保留。

> 手機 1.5.1 已移除球場定位與校正，改名「投籃訓練」，加入系統相簿影片與球員刪除／30 天內還原。AI 漏算仍待修正，功能測試不代表辨識準確；見 [最新手機說明](mobile-android/README.md)。

> 2026-10-19 手機新版 **1.4.0 練球小島**：直式球員選擇、海島球場首頁、單項／多項目標、達標音效與加練、AI 標示錄影、每日／每輪比較、編輯紀錄、30 天垃圾桶。切背景或鎖屏會結束並儲存本輪。請以 [最新手機說明](mobile-android/README.md) 為準；以下單一相機畫面敘述為舊版歷史。

更新：2026-10-04。電腦版啟動方式保留，新增 Android App、影片視覺化及 MediaPipe 三種角度分析，沒有重新訓練模型。

手機版已更新為 1.3.0 單一相機分析畫面，球路拋物線判斷出手、最新影格優先、骨架獨立降頻，並直接顯示未確認出手的原因；支援橫直向與中斷後自動恢復。手機影片匯入／錄影／歷史／匯出操作已移除。停止保留預覽，電腦版維持原有功能；操作與驗證範圍以 [mobile-android/README.md](mobile-android/README.md) 及 [幀率與漏判報告](mobile-android/verification-a54/RATE-SHOT-FIX-1.3.0.md) 為準。

手機安裝檔：**[SwishAI-Android-debug.apk](mobile-android/dist/SwishAI-Android-debug.apk)**。傳到 Galaxy A54，允許此來源安裝，開啟後允許相機，模型就緒後按「開始分析」。詳細操作、模型設定及建置：[手機中文 README](mobile-android/README.md)。已連接 A54 驗證相機及 Android 推論；實際球場投籃準確率仍待驗證。

已接上 `train-4/weights/best.pt`。此模型為 YOLO11n，五類別，約 5.5 MB。

計數已改善：投籃預設門檻為 0.5；同一段持續投籃姿勢只記一次。進球使用追蹤前的球位置，要求球從籃框上方向下穿過。若有尚未得分且未過期的出手，只記進球；若沒有，確認穿框後補記一次出手及一次進球，支援投籃者在畫面外的情況。進球冷卻為 0.5 秒；單張「Ball in Basket」偵測不會直接加分或補加投籃。

新規則適合固定相機、單一主要籃框的影片。球被遮擋、模型漏掉球路或漏掉投籃時仍可能漏算；目前使用多影格幾何規則，尚未完成多球場準確率評估。`Ball in Basket` 門檻保留給畫面顯示；進球統計由球路確認。球路分析會保留較弱的球／籃框候選，由連續位置驗證，和畫面上顯示框的門檻分開。

第二次改善：允許最長 1 秒的球偵測缺口，以前後位置連線確認是否穿過籃框，且仍需看到向下離開籃網，碰框向上彈回不計分。低於投籃主門檻的姿勢需連續 3 幀、有相符的人物，並確認球相對頭部向上離手才計出手。使用者提供的兩段影片分別為 5 投 1 中、8 投 3 中，均納入 `test_scoring.py` 的逐幀資料回歸測試。新影片的完整分析記錄見 `verification-recent.json`。

在專案目錄開啟兩個 PowerShell 終端，分別執行：

```powershell
.\start-backend.ps1
```

```powershell
.\start-frontend.ps1
```

電腦瀏覽器開啟 http://localhost:5173，API 文件為 http://localhost:8000/docs，模型狀態為 http://localhost:8000/health。

操作：選擇籃球影片，選擇 Full Tracking、Stats & Effects 或 Stats Only，按開始；可調整五類別信心門檻、啟用前 15 秒測試模式、停止分析或下載完成影片。完整模式最多分析前 180 秒，完成後附加 5 秒統計畫面。保持來源 FPS，使用 `BE/tools/ffmpeg.exe` 轉為可在瀏覽器播放的 H.264，沒有音訊。可用 `SWISHAI_FFMPEG` 指定執行檔；[來源與授權](BE/tools/NOTICE.md)。

新面板有偵測框、軌跡、統計、骨架、角度及左右投籃手選項，套用於下一次分析與輸出。新顯示開關可覆寫原模式的框線／統計顯示；特效仍依模式。分析中顯示最新已處理影格，完成後可播放／下載影片與逐次出手 JSON。框線和骨架已畫進影格，與影片一同縮放。處理預覽速度依電腦效能而定。

原始上傳與輸出預設保留，不再每 30 分鐘自動刪除。如需原保留時間政策，設定 `SWISHAI_RETENTION_SECONDS`。

後端使用 `BE/.venv311`，舊 Python 3.14 `.venv` 已備份後清理。3.11 環境內的 PyTorch 2.5.1 / torchvision 0.20.1 使用本機已可執行的套件副本，其餘依賴由 pip 安裝。重建時使用 Python 3.11 並安裝 `BE/requirements-runtime.txt`。目前 `.venv311/pyvenv.cfg` 仍使用 `../basketball-shot-analysis-main/.python311` 作為基底，不可刪除該基底。

預設使用你提供的權重，可透過 `SWISHAI_MODEL_PATH` 指定另一份相同類別順序的模型。實際權重 class names 為數字 0～4；核對程式和附帶驗證標註圖後依序對應 Ball、Ball in Basket、Player、Basket、Player Shooting，没有把一般 YOLO 的其他類別當成人物。原始 data.yaml 未提供。

同一 Wi-Fi 的手機可開啟 `http://電腦區網IP:5173`，使用電腦後端分析。正式部署需設定 API 反向代理或 `VITE_API_URL` 後重新建置；Vite 開發代理不包含在 build 產物內。

手機離線移植與限制請見 [MOBILE-ASSESSMENT.md](MOBILE-ASSESSMENT.md)。原始專案說明保留在 [README-original.md](README-original.md)。

## 視覺化、姿勢與出手角度

球員藍框、籃框青框、籃球黃框，附名稱與信心分數。軌跡保留最近 1.5 秒，排除大幅跳動；球消失 0.65 秒或重新分析時清除，多球身份有歧義時不串接。狀態用藍／紫／綠／紅表示正常／待判定／進球／未進。未進需連續由框旁落下的證據；球消失或逾時顯示「無法判定」，不直接算投失。

MediaPipe Pose Lite 最多處理 3 位完整人物，優先對應 YOLO 投籃者，否則參考球與手腕位置；有歧義不混用關節。必要時對確定的球員框補充裁切分析，映回原圖。肩／肘／腕的 visibility 與 presence 都足夠才繪製與計算。

- 手肘角度：肩—肘—腕夾角，0～180°，不限制最高 90°。
- 前臂仰角（2D）：肘指向腕，相對無方向的畫面水平線；水平分量取絕對值，向上為正、向下為負，-90～90°。
- 初始球路角度（2D）：確認離手後至少 3 個一致上升位置，用位置對時間的斜率估計；不複製前臂仰角。

保留 0.5 秒原始姿勢歷史。球接近手腕再連續向上遠離才確認離手，且手須抬到肩附近，避免把運球反彈當出手。球晚出現只允許最長 0.18 秒、低殘差上升球路回推，還要接近同一人物先前可靠手腕；紀錄標示 `release_method`。缺資料為 JSON `null`／畫面「無法判定」。即時角度平滑；出手保留原始瞬間值約 4 秒，加入逐次紀錄。

**二維角度受拍攝方向影響，建議側面且肩、肘、腕清楚可見。沒有標準／不標準評分，未完成人工角度真值誤差評估。** 摘要的「未確認進球」包含未進與無法判定，不代表全部已證實投失。

兩個版本共用 Pose 資產 `mobile-android/app/src/main/assets/pose_landmarker_lite.task`；重新下載執行 `./mobile-android/tools/download-assets.ps1`。

## 2026-10-04 驗證與清理

```powershell
.\BE\.venv311\Scripts\python.exe -m unittest test_scoring test_overlay
.\BE\.venv311\Scripts\python.exe verify_visualization.py
```

本次 37 項 Python 測試、21 項 Android JVM 測試、App 與裝置測試 APK 建置／Lint、前端 lint／build、pip check，以及 ONNX 三尺寸數值比對。規則重播維持 5 投 1 中、8 投 3 中與最新前 8 秒 1 投 0 中。

實際電腦 15 秒影片完成 YOLO＋Pose＋H.264、保持 30 FPS；首球取得手肘 169.52°、前臂仰角 65.62°、初始球路 51.59°，為程式二維估計而非人工真值。結果：[verification-visual-pose.json](verification-visual-pose.json)、[verification-visualization.json](verification-visualization.json)。API 驗證包含預覽 JPEG、紀錄下載、獨立顯示開關、左右手選項、重複啟動拒絕、停止及 H.264 播放速度。

尚待 A54 實機：相機權限、背景恢復、旋轉／鏡像對齊、Android JNI 推論、錄影／檔案匯出、FPS／發熱／電量。多人、低光、小球及角度真值仍需人工標記評估。

已清理兩個被取代的 Python 環境，完整備份、逐檔 SHA256 一致後才刪除；其他主要專案、模型、資料集、訓練結果與影片保留。外部備份：`C:\Users\<user>\Desktop\SwishAI-recovery-20261004`。原始位置、理由、還原方式與保留清單：[WORKSPACE-CLEANUP.md](WORKSPACE-CLEANUP.md)。

可重跑實際影片驗證：

```powershell
.\BE\.venv311\Scripts\python.exe .\verify_runtime.py ..\.audit\real_clip.mp4
```

驗證結果寫入 `verification.json`，包含三種模式的實際狀態、計數、耗時與輸出影片位置。

本次驗證：三模式都完成同一段 403 幀影片，均回報 4 次投籃、1 次進球、25% 命中率。輸出影片可重新讀取，包含 5 秒摘要。前端 build/lint、套件依賴檢查通過；開發服務透過前端代理上傳、設定門檻、啟動及停止分析也通過，結果在 `verification-live.json`。尚未在實際手機驗證，也未以人工標記評分。

上述 `verification.json` 是改善前的功能重現記錄。改善後以使用者確認的「5 投 1 中」影片驗證，完整結果見 `verification-improved.json`；逐幀重播結果見 `diagnostics/890289c7-bf2f-43b6-9885-4643b38adb0a/scoring-after.json`。可用 `test_scoring.py` 驗證向下穿框、碰框彈回、持球、框外落球、同一投籃不重複加分及冷卻邊界。
