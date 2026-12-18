# 籃球 AI 專案總覽與實測結果

> **2026-10-04 SwishAI 更新**：已完成 YOLO11n 電腦影片視覺化、MediaPipe 姿勢／角度、Android 本機相機 App 與可安裝 APK。請看 [最新中文說明](x06fu.6/README.md)、[Android 安裝](x06fu.6/mobile-android/README.md)、[清理與備份](x06fu.6/WORKSPACE-CLEANUP.md)。其餘原盤點敘述是 2026-10-01 的歷史驗證，SwishAI 狀態以新版文件為準。


| 專案 | 類型 | 功能 | AI模型 | 輸入 | 輸出 | 是否可運作 |
|---|---|---|---|---|---|---|
| [Basketball Shot Detection](Basketball-Shot-Detection-main/README.md) | 電腦 | 出手與進球計數 | 自訂 YOLOv8 | 影片／攝影機入口 | 標註影片、2/4 計數範例 | **已成功跑真實完整影片**；攝影機未測 |
| [Shot Tracker](shot-tracker-main/README.md) | 網頁＋電腦 | 球路、姿態、投籃紀錄 | RF-DETR Small＋Keypoint | 影片 | MP4、JSONL、統計 | **部分**：完整套件／50 項測試／網頁／公開姿態成功，缺私人偵測 Key |
| [AI Basketball Analysis](AI-basketball-analysis-master/AI-basketball-analysis-master/README.md) | 網頁＋電腦 | 圖片偵測、姿態、球路 | TF Faster R-CNN＋BODY_25 | 圖片／影片 | 圖片、JSON、影格、軌跡圖 | **已成功重測原模型、影片與 HTTP API** |
| [Basketball Shot Analysis](basketball-shot-analysis-main/README.md) | 網頁＋電腦 | 姿勢分析、雙影片比較 | YOLOv5＋MediaPipe Pose | 影片 | 影片、角度與比較表 | **已成功**：原模型、兩段影片、轉檔、比較頁與 HTTP |
| [HeatCheck](heat-check-master/heat-check-master/README.md) | 手機＋API | 手機投籃、登入與紀錄 | 自訂 YOLOv8／TFLite | 相機；原型讀影片 | 手機統計、資料庫；原型紀錄 | **部分**：原型及後端成功，無實機／外部設定 |
| [SwishAI](x06fu.6/README.md) | 電腦＋Android | 偵測、球路、姿勢與角度 | YOLO11n／ONNX＋MediaPipe | 影片／手機相機 | H.264、JSON、APK | **電腦實測與 APK 建置通過**；手機實機待驗證 |

本次盤點包含後來加入的 SwishAI，共 **6 個主要專案**。HeatCheck 的手機、後端、Python 原型及 shared 是同一個 workspace；SwishAI 的 FE、BE 是同一個前後端專案。`.venv`、`.python`、快取、模型及測試工具不是新的應用程式專案。

檢查日期：2026 年 10 月 1 日。以下結果是本機範例與指定測試的結果，不是所有影片、硬體與部署方式都已通過。

原則是 **先讓原專案正常運作，再考慮升級模型**。沒有換掉、重新訓練或刪除原權重；舊 README 保留為各專案的 `README-original.md`。AI 和 HeatCheck 的程式真正位於內層同名資料夾，安裝／啟動時注意位置。

## 子資料夾入口

前後端及手機程式分開放在子資料夾；下表都是上述主專案的組件，不另計主專案數。

| 組件 | 中文入口說明 |
|---|---|
| SwishAI 網頁前端 | [README](x06fu.6/FE/README.md) |
| SwishAI 分析後端 | [README](x06fu.6/BE/README.md) |
| HeatCheck 手機 App | [README](heat-check-master/heat-check-master/mobile/README.md) |
| HeatCheck API 後端 | [README](heat-check-master/heat-check-master/server/README.md) |
| HeatCheck 電腦模型原型 | [README](heat-check-master/heat-check-master/model/README.md) |
| HeatCheck 共用型別套件 | [README](heat-check-master/heat-check-master/shared/README.md) |

## 先理解三種類型

- **電腦計算型**：影片輸入電腦，由電腦執行 AI 模型辨識球、球員或框，再顯示分析結果。
- **網頁型**：用瀏覽器上傳影片，由電腦上的後端與 AI 分析，網頁顯示結果。手機能開網頁不等於模型在手機執行。
- **手機型**：模型在手機中處理相機畫面。這裡只有 HeatCheck 已具備原生手機推論程式，但還沒有本次實機驗證。

## 本次真正驗證了什麼

最終結果彙整：[final-verification.json](.audit/final-verification.json)。早期安裝日誌可能保留已修正的錯誤；目前狀態以此彙整及最新檢查紀錄為準。

| 驗證 | 結果 | 不代表什麼 |
|---|---|---|
| 原始 Python 程式語法 | 61 個來源檔通過（不含虛擬環境／快取／第三方 OpenPose） | 不代表模型與所有研究 Notebook 已執行 |
| Basketball Shot Detection | CPU 處理真實範例完整 403 影格；step=1、2 均回報 2/4，輸出均為 403 影格；垂直軌跡回歸成功 | 不代表全場景準確或攝影機／GPU 已測 |
| HeatCheck Python 原型 | 同片跑完，2 次出手、0 次進球；4 類模型載入成功 | 計數與另一專案不同，仍需人工標註 |
| HeatCheck TFLite | 兩份檔案 SHA 相同，float32 [1,640,640,3] → [1,8,8400] 與程式相符 | 只解析格式，沒有手機實際推論 |
| Shot Tracker | Python 3.12 完整模型套件、pip check、50 項測試、Uvicorn 200；真實 CPU 姿態取得 17 關節 | 球／框使用腳本測試；私人偵測模型與完整 AI 投籃仍未測 |
| HeatCheck Next.js | 安裝、兩邊 TypeScript、正式 build、首頁 200、未登入 API 401 成功 | 尚無資料庫／OAuth／手機保存紀錄實測 |
| HeatCheck 手機打包 | Expo 版本檢查通過；iOS／Android Hermes JavaScript 包成功產生 | 未進行原生編譯或手機攝影機／TFLite 推論 |
| SwishAI | React build／lint、Uvicorn、上傳及 CORS 成功；缺模型正確回報 503 | 缺原 YOLO11s 權重，沒有分析成功 |
| TensorFlow 專案 | 原模型圖片、25 個影片分析影格、結果頁、軌跡檔及真實 Flask HTTP 成功；首次 DLL 失敗後重試成功 | 只測範例；多人、長片與 GPU 未測 |
| YOLOv5／Streamlit 專案 | 兩段真實影片分別 2/4、2/5；Pose、輸出、H.264 轉檔、分析與比較頁、HTTP 成功 | 抽幀處理；沒有全部拍攝角度與多人驗證 |

可重複驗證工具為 `verify_projects.py`（語法與模型／影片）、`verify_services.py --ai`（實際 HTTP 服務，測完自動停止），以及 YOLOv5 專案的 `verify_runtime.py`。結果存於 `.audit/verification-full.json`、`.audit/services.json`、`.audit/syntax.json`、`.audit/tflite.json`、`.audit/ai-runtime.json`、`.audit/streamlit-runtime.json`、`.audit/mobile-setup-results.json`；生成的測試影片也在 `.audit`。HTTP 實測使用額外測試埠，不會改掉專案正常預設埠。

本次沒有驗證：手機實體攝影機、Android／iOS 原生安裝、GPU、所有長影片、外部資料庫、登入後 API、Notebook 訓練流程。下面各專案啟動命令都以**已進入該專案真正根目錄**為前提。

## 目前需要你補齊的項目

| 專案 | 需要什麼 | 應怎麼處理 |
|---|---|---|
| Python 3.11 環境 | 首次遇到 DLL 政策錯誤，後續 SSL／TensorFlow 已成功重測 | 目前不是 Flask 阻擋；如重現再由管理員檢查，不需換模型 |
| Shot Tracker | Roboflow API Key、私人偵測模型存取權、首次下載其權重 | Python 3.12／模型套件／公開姿態已完成；填本機 `.env`，不要將金鑰貼對話 |
| HeatCheck | Neon DATABASE_URL、JWT_SECRET、Google／Apple 登入設定 | 已建 server/.env.example；依原 schema 建表後實測 |
| HeatCheck 手機 | Android SDK／手機或 macOS／Xcode／iPhone、可連後端的 IP | 用 development client；Expo Go 不包含所有原生模組 |
| SwishAI | 原五分類 best.pt | 放 BE 預設 weights 位置或設 SWISHAI_MODEL_PATH；不是任意通用 YOLO 模型 |

## 最後總結與下一步

**已成功執行**：Basketball Shot Detection 的原模型完整影片分析；AI Basketball Analysis 的原模型圖片／影片與 Flask HTTP；Basketball Shot Analysis 的 YOLOv5／MediaPipe 兩段影片與 Streamlit；HeatCheck 的 Python 原型。原型跑得動與辨識準確度是兩回事。

**只能部分執行**：Shot Tracker（測試／頁面）、HeatCheck（API／模型原型，沒有完整手機功能）、SwishAI（前後端／上傳，缺模型）。

**目前無法完成的功能**：Shot Tracker 的私人模型推論、SwishAI 的缺檔模型分析、HeatCheck 的實機相機與外部登入／資料庫。原因列於上表，沒有宣稱這些已成功。

電腦最適合先用 Basketball Shot Detection，已驗證且不用 API Key；需要姿態／比較表則用已跑通的 Basketball Shot Analysis。現成網頁可先用 Streamlit 或 Flask；SwishAI、Shot Tracker 也適合網頁架構，但先補權重與 Key。手機端最有機會是 HeatCheck，已有 React Native／TFLite 程式且兩平臺 JavaScript 打包成功；單純 YOLOv8 計數器也可作為手機化基礎，但轉模型不等於完成相機、UI 和耗電最佳化。

下一步依優先順序：

1. 先補原權重／Key 與外部設定，讓現有功能真的可用。
2. 完成 HeatCheck development client 與手機連線，驗證相機、推論、登入、資料庫紀錄。
3. 對相同影片建立人工真實投籃標記，比較漏偵測、誤計數及速度；先調規則與閾值。
4. 再針對失敗場景補資料微調現有模型，最後才比較新模型；不因版本號而重寫專案。

## 各專案詳細說明
# Basketball Shot Detection（電腦投籃計數）

| 項目 | 說明 |
|---|---|
| 專案類型 | 電腦計算型 |
| 一句話功能 | 把籃球影片交給電腦，辨識球和籃框並計算出手、進球次數。 |
| 程式語言 | Python |
| 主要框架／套件 | Ultralytics、PyTorch、OpenCV、NumPy、dill |
| AI／Computer Vision | YOLO 物件偵測、距離追蹤、球與籃框的軌跡規則 |
| 模型 | 原有自訂 YOLOv8：`bball_model.pt`（約 6.25 MB） |
| 辨識目標 | 0=ball（籃球）、1=hoop（籃框）；已實際讀取模型類別。 |
| 輸入 | 影片；程式也接受 OpenCV 攝影機編號，但本次沒有攝影機實測。 |
| 輸出 | 標註 MP4、進球數／出手數；由原 `.run()` 回傳統計。 |
| 是否可直接執行 | 可以，已安裝本機環境並完成真實影片測試。 |

## 安裝方式

在本專案資料夾開啟 PowerShell。乾淨安裝建議 Python 3.11 或 3.12：

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
```

這臺電腦現有 `.venv` 沿用系統 Python 3.14 的 PyTorch／OpenCV，另外安裝 dill；可直接使用，不需再建立。搬到其他電腦請重新安裝，不能只搬 `.venv`。

## 啟動方式

```powershell
.\.venv\Scripts\python.exe run.py "影片路徑.mp4" --output "output/result.mp4" --step 1
```

使用資料夾內的範例：

```powershell
.\.venv\Scripts\python.exe run.py "../basketball-shot-analysis-main/input/two_score_two_miss.mp4"
```

攝影機入口為 `run.py 0`，未驗證實機。也可繼續使用原 `Shot_Detector` 類別；未移除多球、多籃框支援。

## 已完成修正與實測

- 修復 `self.verbose` 未初始化就被使用，新增必要套件清單及 CLI。
- 模型預設位置改為依程式檔案定位，錯誤輸入／無法寫影片會明確報錯。
- 修復垂直球路的除以零；保留原投籃判定方式。
- 修復抽幀時輸出影片漏寫影格與 `.mp4.mp4` 檔名。
- 完整處理範例影片 403 影格，step=1、2 都輸出 403 影格，都回報 **2 次進球／4 次出手**。
- 垂直球路回歸檢查通過；`pip check` 通過。記錄位於總資料夾 `.audit/verification-full.json`。

## 已知問題或限制

成功跑完一段影片不代表所有場景都準確；遮擋、遠距小球、多人及多球交錯仍可能誤判。抽幀越多越容易漏掉關鍵位置。沒有另外訓練、沒有驗證 GPU、攝影機或手機端。此版輸出為 MP4V，下載在電腦播放較可靠；若做成網頁，建議另外轉為 H.264。

## 模型改進建議

現在的 YOLOv8 負責找球與籃框，進球由程式規則判斷。模型在範例能用，**目前不需要為了版本較新就重新訓練**。先人工標註更多不同球場影片，分開記錄「偵測漏球」與「投籃規則誤判」。只有偵測本身持續漏掉小球、暗光球或籃框時，才值得用這些失敗影格微調原模型。

未來可比較 YOLO11n／s 或 YOLO26n，但要使用同樣的籃球／籃框類別資料；通用預訓練權重不能直接代替籃框模型。潛在優點是特徵與部署選項改善，是否較準必須實測。缺點是需要重新訓練／驗證、修改相容性，較大的版本可能變慢、需要 GPU 才能達到即時速度。手機化先考慮既有模型匯出與量化。本次沒有更換權重。[官方模型比較](https://docs.ultralytics.com/compare)

原作者說明與來源保留在 [README-original.md](Basketball-Shot-Detection-main/README-original.md)。


---

# Shot Tracker（本機影片分析網頁）

| 項目 | 說明 |
|---|---|
| 專案類型 | 網頁型；AI 在電腦執行 |
| 一句話功能 | 在瀏覽器上傳影片，由本機電腦分析投籃，再下載標註影片和逐次投籃紀錄。 |
| 程式語言 | Python；內嵌 HTML／JavaScript |
| 主要框架／套件 | FastAPI、Uvicorn、PyTorch、RF-DETR／Inference、ONNX Runtime、NumPy、OpenCV、Supervision、FFmpeg；pytest |
| AI／Computer Vision | RF-DETR 偵測、姿態關鍵點、球路追蹤、狀態機、幾何校正 |
| 模型 | RF-DETR Small 自訂偵測器；RF-DETR Keypoint Preview（COCO-17） |
| 辨識目標 | 偵測器只取 ball、rim；姿態模型找主要球員 17 個關節點。 |
| 輸入 | 已錄製影片；`sources/camera.py` 是未完成入口，不能宣稱即時攝影機已支援。 |
| 輸出 | 分割畫面標註 MP4、`shots.jsonl`、命中率／連續進球等統計；校正足夠時纔有可靠公尺單位。 |
| 是否可直接執行 | 網頁、50 項測試及真實公開姿態模型成功；完整投籃分析仍缺私人偵測模型的 Key 與存取權。 |

## 安裝方式

**本機已建立完整 `.venv-models`（Python 3.12.14）並安裝原模型套件，不需要重建。** `.venv` 是較早的 Python 3.14 引擎測試環境；真正 AI 請用 `.venv-models`。以下是另外一臺電腦的安裝方式：

```powershell
py -3.12 -m venv .venv-models
.\.venv-models\Scripts\python.exe -m pip install -e ".[dev,video,web,models]"
Copy-Item .env.example .env
```

在 `.env` 填入自己的 `ROBOFLOW_API_KEY`，不要將真實金鑰公開。若只做引擎與網頁測試，可安裝 `".[dev,video,web]"`。

模型依賴保持原本 `inference==1.3.10`、`rfdetr==1.9.2`，沒有任意改版。偵測器 ID 是 `aarnavs-space/basketball-shooting-robot-kbsro-1-rfdetr-small-t1`；Key 要有存取此模型的權限。首次載入仍需網路下載私人偵測權重。不是取得任意一個公開 RF-DETR 權重就能辨識籃框。

公開姿態權重已依原類別下載到 `.model-cache/rf-detr-keypoint-preview-xlarge.pth`，CPU 真實影格推論成功，取得 17 個 COCO 關節。啟動會沿用專案快取；已設定的 RF_HOME／ROBOFLOW_HOME 不會被覆蓋。沒有以此姿態權重替代球／框模型。[官方姿態說明](https://github.com/roboflow/rf-detr/blob/develop/docs/learn/run/keypoints.md)

## 啟動方式

```powershell
.\.venv-models\Scripts\python.exe -m app.server
```

開啟 http://127.0.0.1:7878 。模型延遲至首次上傳時載入，**首頁能開啟不代表模型已經可以分析**。按 Ctrl+C 停止。

```powershell
.\.venv-models\Scripts\python.exe -m pytest -q
```

## 已完成修正與實測

補上 `web` 套件羣組（FastAPI、Uvicorn、multipart、HTTPX）、影片 FFmpeg 套件，以及多頂層 Python 套件的安裝設定；原 Quickstart 漏列的依賴已補齊。

完整模型環境安裝、`pip check`、全部 **50 項 pytest** 均通過。上游套件混裝 OpenCV 4.10／5.0 曾使 cv2 無法匯入，已在 models 羣組對齊三種 wheel 為 4.10.0.84。測試包含合成投籃、上傳 API、影片渲染與短音訊不截斷影片。實際啟動 Python 3.12 Uvicorn，首頁 HTTP 200。

公開姿態模型已真正推論，證據為 `.audit/tracker-pose-runtime.json`；測試中的球／框偵測器仍是腳本模擬，**未完成私人 RF-DETR Small 偵測及完整 AI 投籃流程**，不將 50 項測試當作私人模型驗證。

## 已知問題或限制

仍缺私人偵測模型的 Key、存取權及權重；完整套件與公開姿態模型已補齊，沒有重訓原 Roboflow 模型。即時攝影機入口尚未完成。單一主要投籃者、固定攝影角度較適合；公尺速度、釋放高度需校正，否則不能把估計數字當實際量測。沒有手機原生部署實測。

## 模型改進建議

RF-DETR Small 的 ball／rim 類別已符合計數需求，COCO-17 姿態足以估計手肘／膝蓋角度。**先補 Key 和權重、跑真實影片，再決定是否需要重訓**。若漏檢遠處小球才補標註微調球模型；姿態模型不因版本新舊就重訓。

若之後想降低電腦或手機計算量，可比較 MediaPipe Pose Landmarker 或小型 YOLO 姿態模型；優點是有機會較省資源，缺點是關節定義、座標、可信度及選人方式都要重新對接，角度結果需要重新核對。原 RF-DETR 預覽 API 升級也可能改變關節排列。較大的偵測器可能提升漏檢表現，代價是較慢與較高 GPU／記憶體需求。本次未換模型。[MediaPipe 官方姿態說明](https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker?hl=en)

原作者說明保留在 [README-original.md](shot-tracker-main/README-original.md)。


---

# AI Basketball Analysis（Flask 圖片／影片分析）

| 項目 | 說明 |
|---|---|
| 專案類型 | 網頁型；電腦 CPU 分析 |
| 一句話功能 | 用瀏覽器上傳圖片或影片，在電腦辨識籃球、籃框並分析投籃姿勢與軌跡。 |
| 程式語言 | Python、HTML、JavaScript、CSS |
| 主要框架／套件 | Flask 3.1.2、TensorFlow 2.15.1 的 TF1 相容 API、OpenCV DNN、NumPy、SciPy、Matplotlib |
| AI／Computer Vision | Faster R-CNN 物件偵測、BODY_25 熱圖姿態解碼、軌跡曲線擬合 |
| 模型 | `inference_graph/frozen_inference_graph.pb`；OpenPose BODY_25 的 `pose_iter_584000.caffemodel` |
| 辨識目標 | 球、籃框；姿態模型提供身體關節供手肘／膝蓋角度與出手分析。 |
| 輸入 | 圖片、影片；內含範例圖片與影片。 |
| 輸出 | 標註圖片、JSON 偵測 API、MJPEG 分析影格、投籃統計與軌跡圖。不是所有功能都產生下載 MP4。 |
| 是否可直接執行 | **可以，已成功重測原模型、圖片／影片與真實 HTTP API**。 |

## 安裝方式

真正的專案在外層同名資料夾內。已有 Python 3.11 的 `.python`／`.venv` 與模型；原入口會切換至該環境。乾淨安裝用正式 Python 3.11：

```powershell
py -3.11 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
```

保留 `inference_graph`、`OpenPose/models/pose/body_25` 下的 `.caffemodel` 與 `pose_deploy.prototxt`。這些必要模型已存在，並非本次缺少權重。推論不需要重新下載資料集或 API Key。

## 啟動方式

```powershell
python app.py
```

或明確使用 `.venv\Scripts\python.exe app.py`；網頁預設 http://127.0.0.1:5000 。驗證命令為：

```powershell
.\.venv\Scripts\python.exe verify_runtime.py
```

## 已完成實測與環境紀錄

套件 `pip check` 通過、必要權重與 BODY_25 設定檔存在。但是 `verify_runtime.py` 在匯入 TensorFlow 前後分別遇到 OpenSSL／TensorFlow DLL 載入失敗。移出受限工具環境重測仍相同；直接載入 `libcrypto-3-x64.dll` 回傳 **WinError 4551（應用程式控制政策阻擋）**。

後續重試時，兩個既有 Python 的 SSL 均成功載入；原因未確認，沒有改 Windows 安全政策。再次執行 `verify_runtime.py` **成功**：原模型辨識 Hoop／Basketball，範例影片產生 25 個分析影格、1 次出手／1 次進球，結果頁與軌跡檔檢查通過。另實際啟動 Flask，首頁與圖片 JSON API 都是 HTTP 200。不要使用舊輸出圖判定成功；本次證據在總資料夾 `.audit/ai-runtime.json` 與 `.audit/services.json`。

## 已知問題或限制

現有 `src/pose_cpu.py` 用 OpenCV DNN 對 BODY_25 熱圖取最大值，**是單人 CPU 解碼，不是原生 OpenPose 的多人 PAF 關節配對**。多人入鏡可能拼錯關節；CPU 處理長片可能很慢。保留原 OpenPose 程式與權重，未刪功能。圖片、影片會寫入既有 static 資料夾；不適合多人同時處理，需另外做工作隔離。

## 模型改進建議

當前球／框偵測是既有 TensorFlow Faster R-CNN；原說明如此記載，模型檔內也有 InceptionV2 節點。BODY_25 負責姿態。**原模型已跑通，沒有必要因為舊架構就直接重訓**。先判斷錯誤來自偵測、單人解碼或投籃規則；若再出現 DLL 錯誤，先修環境，重訓不能解決政策阻擋。

若 CPU 太慢，未來可比較小型 YOLO11／YOLO26 物件模型，姿態可比較 MediaPipe；潛在優點是較容易維護、較輕量。缺點是必須重新對接框座標、類別、關節及可信度，球／框任務需原類別的訓練資料，未必能重現舊結果。換大型模型可能需要 GPU 才快，手機移植還需轉換與實機驗證。本次保留全部原權重。[YOLO11 官方說明](https://docs.ultralytics.com/models/yolo11)

原作者說明與模型來源保留在 [README-original.md](AI-basketball-analysis-master/AI-basketball-analysis-master/README-original.md)。


---

# Basketball Shot Analysis（姿勢分析／兩段影片比較）

| 項目 | 說明 |
|---|---|
| 專案類型 | 網頁型；Streamlit 本機電腦分析 |
| 一句話功能 | 上傳投籃影片，分析出手時間、手肘／膝蓋角度，並比較兩位球員的影片。 |
| 程式語言 | Python |
| 主要框架／套件 | Streamlit、YOLOv5／PyTorch、MediaPipe、OpenCV、NumPy、SciPy、Pandas、Matplotlib、MoviePy |
| AI／Computer Vision | YOLOv5 偵測球和框、MediaPipe Pose 找關節、幾何角度與軌跡擬合 |
| 模型 | 原 `weights/basket_rim.pt`；還保留 basket_big.pt、basket_small.pt 與另一個 TensorFlow pb。 |
| 辨識目標 | 已載入確認 0=basketball、1=people、2=rim；入口使用球與框，MediaPipe 提供人體關節。 |
| 輸入 | MP4／MOV 影片；可上傳兩段做比較。 |
| 輸出 | 標註影片、出手時間／角度／進球表、軌跡圖片、雙影片比較表。 |
| 是否可直接執行 | 可以；原 YOLOv5／Pose、兩段影片、轉檔、分析表、比較頁及 HTTP 都已實測成功。 |

## 安裝方式

原 `requirements.txt` 混入 macOS 專用 TensorFlow、舊版及預發布套件，且漏列實際匯入的 yolov5。已保留為 `requirements-original.txt`，新清單固定原 YOLOv5／MediaPipe API 相容版本。**使用 Python 3.11，不要用系統 Python 3.14 安裝這份舊姿態 API。**

```powershell
py -3.11 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
```

推論用現有 `weights/basket_rim.pt`，不用為了啟動重新訓練。MediaPipe 0.10.21 保留 `mp.solutions.pose` API；以後升級至 Tasks API 要另外改寫及下載 `.task` 模型，不在本次變更範圍。

## 啟動方式

在本專案資料夾執行：

```powershell
.\.venv\Scripts\python.exe -m streamlit run src/user_interface.py
```

瀏覽器開啟 http://localhost:8501 。原 README 的 `cd source` 是錯的，實際是 `src`；入口已自動定位到 src 並建立輸出資料夾。

## 已完成修正與實測

- 原本使用的 `yolov5.detect.run` 不提供程式預期的自訂框／分數回傳；主分析入口改用同一份 YOLOv5 權重的 `YOLOv5.predict().xyxy`，未換模型。
- 修正空資料夾、影片打不開、Windows X264 編碼器缺少、軌跡圖浮點尺寸、不足三個點不能做二次擬合等問題。
- 修正沒偵測到姿態的未定義變數、球距離紀錄不足的索引、無投籃時除以零與暫存檔不存在。
- 輸出以原 FPS／4 配合每四影格處理一次，避免固定 FPS 導致影片速度失真；MoviePy API 與新套件版本配合。
- 原 YOLOv5 7.0.14 仍使用 `pkg_resources`，已固定 `setuptools<81`；三種 OpenCV wheel 對齊 4.11，`pip check` 通過。
- 真實原權重與 MediaPipe Pose 載入成功；完整分析兩段內附影片，分別 **2 進球／4 次出手**、**2 進球／5 次出手**。
- 輸出分別 100、125 影格，7.5 FPS；MoviePy 成功轉成 H.264，兩個 Streamlit 頁面與分析／比較／空資料表測試通過，實際首頁與 health 都是 HTTP 200。證據為 `.audit/streamlit-runtime.json`；不是僅看舊輸出。

## 已知問題或限制

Python 3.11 環境來自旁邊既有專案；先前 DLL 政策錯誤在重試後未重現，本次實際模型與網頁測試成功，未修改安全政策。影片中沒有姿態時跳過該影格的姿勢分析。每四影格處理一次可能漏球、漏出手。單影片輸出仍為 MP4V，瀏覽器不一定能播放，可下載或轉 H.264；比較功能已實測 H.264 轉檔。固定輸出檔案不適合多人同時使用；先以單一使用者測試。

`src/run_model.py`、`src/run_simon.py` 與 Notebook 是原研究實驗程式，含作者電腦的絕對路徑／自訂 YOLO 回傳假設，保留原檔供研究；不是已驗證的啟動入口。正式入口為上面的 Streamlit 命令。

## 模型改進建議

現在 YOLOv5 找球與框，MediaPipe 找關節，計數仍由規則估計。**先跑通主入口與現有權重，不需要為了新版本重訓**。若原偵測漏球，先補小球、手遮球與不同角度的資料；若關節漂移，先改善拍攝角度和可信度篩選。

可候選比較 YOLO11n／s 或 YOLO26n 與 MediaPipe Tasks Pose Landmarker。優點是維護性與部署選項可能較好；缺點是 `.pt` 相容性、類別編號、關節 API 與時間戳都需要驗證。更大的物件模型可能較慢並需要 GPU；手機可能不能即時運行。換成通用 COCO 權重並不會自動辨識籃框。本次未換權重。[YOLO26 官方說明](https://docs.ultralytics.com/models/yolo26)

原專案說明保留在 [README-original.md](basketball-shot-analysis-main/README-original.md)。


---

# HeatCheck（手機即時投籃 App + API + 電腦原型）

| 項目 | 說明 |
|---|---|
| 專案類型 | 手機型；另有 Next.js API 與電腦 Python 原型 |
| 一句話功能 | 手機對準籃框，在手機上辨識投籃，並把投籃紀錄交給後端保存。 |
| 程式語言 | 手機／後端 TypeScript、JavaScript；模型原型 Python |
| 主要框架／套件 | Expo SDK 55、React Native 0.83、Vision Camera、fast-tflite、Worklets、Next.js 16.2.1、React 19、Drizzle、Neon PostgreSQL |
| AI／Computer Vision | 自訂 YOLOv8、TFLite 手機推論、CoreML（iOS）、軌跡與冷卻規則；Python 用 PyTorch／OpenCV |
| 模型 | `model/best.pt`；`model/best_float32.tflite`；手機副本 `mobile/model/best_float32.tflite` |
| 辨識目標 | 實際是 **4 類**：0=Backboard、1=Basketball、2=Hoop、3=Player。App 使用後三類。 |
| 輸入 | 手機後鏡頭；Python 原型讀取影片。 |
| 輸出 | 命中／未中、連續進球、投籃位置與時間、場次統計、資料庫紀錄；Python 原型輸出終端紀錄。 |
| 是否可直接執行 | Python 原型可用；後端可建置／啟動；手機僅部分驗證，沒有完成實機與登入保存。 |

## 安裝方式

真正根目錄是內層 `heat-check-master`，從這裡安裝整個 workspace：

```powershell
npm install
Copy-Item server/.env.example server/.env.local
Copy-Item mobile/.env.example mobile/.env
```

Node 本次使用 24.21.0／npm 11.19.0。不要分別在子資料夾安裝共享 workspace。請填自己的 Neon `DATABASE_URL`、`JWT_SECRET` 與 Google／Apple 登入設定；`.env.example` 只提供變數名稱，沒有替你建立外部帳號。填完數據庫後，依既有 `server/drizzle` schema／migration 確認並套用資料表；本次未連線或修改外部數據庫。

手機 `.env` 的 `EXPO_PUBLIC_BASE_URL` 應設為電腦局域網 IP，例如 `http://192.168.1.100:3000`。實體手機上的 localhost 指手機自身；Android 模擬器通常用 `http://10.0.2.2:3000`。手機與後端需能互通。

## 啟動方式

後端：

```powershell
npm run dev:server
```

http://localhost:3000 的根頁目前仍是 Next.js 範本頁，**不是已完成的影片上傳分析網站**；實際功能在 `/api/...`，給手機使用。

正式建置／啟動：

```powershell
npm run build:server
npm run start --workspace server
```

手機：

```powershell
npm run start:mobile -- --dev-client
npm run android --workspace mobile
```

第二行需要 Android SDK、ADB 與裝置／模擬器。iOS 本機建置用 `npm run ios --workspace mobile`，需要 macOS／Xcode；本 Windows 電腦不具備。此專案用原生 TFLite、Vision Camera 等，**不能僅靠 Expo Go 完整執行**，要建置 development client。保留原 iOS 26 要求與玻璃／符號介面，Android 部分還需實機核對。

電腦 Python 原型（在 `model` 開終端）：

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe shot-detection.py "影片路徑.mp4"
```

目前已有可用原型 `.venv`，沿用本機 Python 3.14 現有 PyTorch。`test.py "影片路徑.mp4"` 是切分影片實驗，另外需要 FFmpeg／ffprobe 加入 PATH；原缺少 `test.mp4` 已改成由使用者提供影片。

## 已完成修正與實測

- 後端漏列直接使用的 jose 已補；資料庫延後到真正查詢才初始化，無金鑰可以建置與開首頁，但**資料庫功能沒有假資料 fallback**。
- 手機與共用 API 網址改為環境變數；Android 不再強制使用僅 iOS 可用的 CoreML delegate。
- 補 Worklets Babel 插件、CoreML 建置設定、expo-dev-client 與實際使用的原生套件依賴；SVG 轉換器改用 Expo 入口，補上 npm workspace 套件提升造成的 Router Babel 偵測問題。
- Expo SDK 55 相容套件已對齊，版本檢查通過；iOS 與 Android 的 Hermes／JavaScript 匯出都成功。紀錄在 `.audit/mobile-setup-results.json`，這不等於原生 App 已安裝到手機。
- 前後端 TypeScript 檢查通過，Next.js 正式建置成功；實際啟動後根頁 200，無登入 POST `/api/sessions` 返回 401。
- Python `best.pt` 成功載入；完整 403 影格範例跑完，回報 **2 次出手、0 次進球**。與另一個 YOLOv8 專案對同片的 4 次出手／2 次進球不同，需人工標註核對，不聲稱準確。
- 兩份 TFLite SHA-256 完全相同；靜態解析得到 float32 輸入 `[1,640,640,3]`、輸出 `[1,8,8400]`，與目前 App 的索引邏輯一致。這是模型格式檢查，**不是手機推論測試**。

## 已知問題或限制

缺少外部數據庫、Google／Apple 登入設定、實體手機與建置工具；未驗證相機權限、TFLite 實際推論、30/60 FPS、耗電與登入後紀錄保存。Expo 版本檢查與兩平臺 JavaScript 打包已通過，原生編譯仍待裝置／SDK。npm 11 對原生安裝腳本可能要求 `npm install-scripts approve 套件名稱`；本次已完成 esbuild、sharp、unrs-resolver 與 Skia 原生檔案安裝腳本。

原 App 固定 640 輸入、8400 anchors 與上述類別索引；不能任意換模型。Python 原型的幀數冷卻規則與手機運作不完全相同。手機原 README 的 30 FPS 是設計描述，沒有本次實測證據。

## 模型改進建議

現在 YOLOv8 的 4 類已足以支援目前功能。**先修相容性、完成手機實測、比對人工標註，再決定是否重訓**。目前 Python 計數差異也可能是冷卻、遮擋及軌跡規則，不能直接歸咎於模型。

手機優先測現有模型的延遲、縮小輸入尺寸或 INT8 量化；優點是有機會更快、更省記憶體，缺點是小球可能更難辨識、量化需代表性資料，輸出維度改變也要調整程式。若改比較 YOLO11n／YOLO26n，必須維持類別並重新檢查 TFLite schema、後處理、CoreML delegate，較大模型可能使手機掉幀或耗電。未重新訓練、未重新匯出、未換原權重。[Ultralytics 官方匯出說明](https://github.com/ultralytics/ultralytics/blob/main/docs/en/modes/export.md)

原作者說明保留在 [README-original.md](heat-check-master/heat-check-master/README-original.md)。


---

# SwishAI（React 網頁投籃追蹤）

| 項目 | 說明 |
|---|---|
| 專案類型 | 網頁型；AI 在後端電腦執行 |
| 一句話功能 | 用瀏覽器上傳影片，由後端辨識球員、球和籃框，輸出投籃統計及特效影片。 |
| 程式語言 | Python、JavaScript／JSX、HTML、CSS |
| 主要框架／套件 | React 19、Vite 7、Tailwind、FastAPI、Uvicorn、Ultralytics、PyTorch、OpenCV |
| AI／Computer Vision | 自訂 YOLO11s 偵測、ByteTrack、投籃／進球冷卻規則、影片 HUD 特效 |
| 模型 | 預期 `BE/basketball_training/yolo11s_5classes/weights/best.pt`，**此模型不存在**。 |
| 辨識目標 | 0=Ball、1=Ball in Basket、2=Player、3=Basket、4=Player Shooting；須使用這 5 類與同樣順序。 |
| 輸入 | 上傳影片；不是手機端直接跑 AI。 |
| 輸出 | 投籃數、進球數、命中率、標註／特效 MP4；3 種顯示模式保留。 |
| 是否可直接執行 | 前端與後端服務可以；真實 AI 分析缺少原訓練權重，無法完整執行。 |

## 安裝方式

前端（在 `FE`）：

```powershell
npm install
Copy-Item .env.example .env
npm run dev
```

後端（在 `BE`）：

```powershell
py -3.12 -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-runtime.txt
```

`requirements.txt` 保留原訓練／環境版本；`requirements-runtime.txt` 只列啟動必要套件，兼容本次沿用的 Python 3.14 系統 PyTorch。已有本機 `.venv` 可使用。前端 `.env` 的 `VITE_API_URL` 預設為 `http://127.0.0.1:8000`。

## 啟動方式

開兩個終端。後端在 BE：

```powershell
.\.venv\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8000
```

前端在 FE：

```powershell
npm run dev
```

瀏覽器 http://localhost:5173 ，API 文件 http://127.0.0.1:8000/docs ，模型狀態 http://127.0.0.1:8000/health 。**server=running 不代表 analysis_ready=true**。

## 模型缺件與下載／訓練

缺少原 5 類的 best.pt、訓練資料集及訓練用 YAML。先向原作者取得相同模型，放入預設位置；或在啟動前設定：

```powershell
$env:SWISHAI_MODEL_PATH = 'C:\模型資料夾\best.pt'
```

本次檢查 [原專案 Releases](https://github.com/sPappalard/SwishAI/releases) 未找到 release，沒有可直接下載的發布權重。原 README 指向 [作者的 Roboflow 資料集](https://universe.roboflow.com/basketball-6vyfz/basketball-detection-srfkd)；未替你下載資料集或開始 GPU 訓練。若確實拿不到原權重，才考慮用原 5 類資料集、現有 `BE/train_model.py` 重建同一模型，而不是先換新架構。

通用 `yolo11s.pt` 或其他專案的 2／4 類籃球模型不能直接使用：目前邏輯會讀「球在框內」與「球員投籃」類別。後端也會拒絕明顯不是 5 類的權重。

## 已完成修正與實測

- 模型／輸入／輸出路徑改為依 BE 定位，缺模型不再於 import 時讓後端整個啟動失敗。
- 加入延遲載入、health 狀態、缺模型 HTTP 503；前端會顯示具體錯誤及可設定 API 位址。
- 修正前端輪詢依賴、上傳 MIME 為空的例外、短片測試進度、影片 writer 開啟與例外時資源釋放。
- 前端 `npm run build` 及 `npm run lint` 通過，沒有 lint 警告；後端 Uvicorn 實際啟動，根頁／health 為 200。
- 真實影片檔上傳 200、CORS 可連線、React 模組 HTTP 200；開始分析正確回傳 503。**沒有真實 YOLO11 推論或成功分析影片**。

## 已知問題或限制

首要限制是缺權重。介面及 API 雖可用，不能將 HTTP 200 當作分析成功。預設最多處理 180 秒、測試模式 15 秒；完成影片會附加 5 秒統計畫面。輸出 MP4V 在瀏覽器可能無法直接播放，下載後用電腦播放器。原 30 分鐘自動清理 uploads／processed 功能保留，結果要及時保存。共享模型與背景工作目前適合單一使用者，不能保證多個影片同時分析正確。

## 模型改進建議

原模型是 YOLO11s 的 5 類專用權重，類別已符合功能。**缺檔不是模型太舊，先找回原權重，不需要直接換 YOLO26 或把整個專案重寫**。若原權重不可取得，為了恢復原功能才需要重新訓練同一模型。

跑通後，先逐類檢查 Ball in Basket、Player Shooting 的漏判；這兩類直接影響進球／出手計數，應補標註及調閾值。未來可比較較大 YOLO11m 或 YOLO26 小型版，優點可能是辨識改善／部署選擇更多，缺點是須重訓全部 5 類、驗證追蹤與冷卻效果，較大版本可能更慢、需 GPU，不適合手機即時運行。[YOLO11 官方模型清單](https://docs.ultralytics.com/models/yolo11)

原作者說明、授權及圖片保留在 [README-original.md](x06fu.6/README-original.md)。
