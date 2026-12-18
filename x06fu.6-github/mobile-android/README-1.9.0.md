# x06fu.6 1.9.0：兩段式偵測、假球過濾、嚴格出手判定

所有門檻都在 `app/src/main/assets/detection.properties`，App 啟動時讀取；
想不重裝就調參數：編輯 `detection-override.properties`（只寫要改的行），雙擊 `執行-推送偵測參數.cmd`，App 結束這輪、重新進訓練畫面即生效。
要退回 1.8.1 的判定：覆寫檔寫 `strictShots=false`、`twoStage=false`、`staticFrames=0`。

## 改了哪些檔

| 檔案 | 內容 |
|---|---|
| `DetectionConfig.java`（新） | 全部可調參數、讀檔、格式錯誤時保留預設並記警告 |
| `TwoStage.java`（新） | 問題 1：每幀要跑哪幾次推論、高解析度籃框 ROI 的位置、全畫面與 ROI 結果合併 |
| `BallFilter.java`（新） | 問題 2：手動遮罩、自動籃板遮罩（預設關）、靜止過濾 |
| `ShotGate.java`（新） | 問題 3：嚴格出手判定（上升 → 框上 N 幀 → 框下 N 幀） |
| `AnalysisEngine.java` | 接上上面三個；防瞬移（追蹤編號 `trackId`）；嚴格模式下舊的寬鬆出手來源（BALL_ARC、SHORT_HOOP_APPROACH、ABOVE_HOOP_DESCENDING、「確認穿框補記出手」）不再直接加出手 |
| `ShotDebug.java` | 穿框判定的水平範圍改成可調（`makeZoneHalfWidthRims`） |
| `ShotJudge.java` | 嚴格模式下，判官沒看到出手的球（出手由引擎事後確認），改用引擎的進／沒進結果 |
| `MainActivity.java` | 相機分析解析度改成 1280；縮成 640 追蹤，籃框 ROI 從 1280 原圖裁；疊圖座標換算；每 2 秒寫一行 `Strict(1.9)` 診斷紀錄 |
| `StrictShotTest.java`（新） | 15 項單元測試（紅框＋運球不算、瞬移切斷、遮罩、靜止、上下 N 幀可調、ROI 合併…） |
| `tools/replay/ReplayStrict.java`、`replay_server.py`、`run_strict.py`、`score_strict.py`、`執行-1.9比較.cmd` | 電腦端用影片回放比較 1.8 vs 1.9 |
| `tools/replay/pick_mask.py` | 在影片畫面上框籃板紅框，印出遮罩座標 |
| `tools/replay/mine_negatives.py` | 收集紅框誤判的負樣本，準備重新訓練 |

## 參數與建議初始值

「框寬」= 畫面中籃框的寬度，用它當尺規，手機遠近不同也能用同一組數字。遮罩用畫面比例（0～1）。

### 問題 1：兩段式偵測

| 參數 | 預設 | 說明與調整建議 |
|---|---|---|
| `cameraLongSide` | 1280 | 相機分析影像長邊。640 = 舊版。手機夠快可試 1920（籃框更清楚，但轉圖較慢、較熱） |
| `trackingLongSide` | 640 | 整張追蹤用；判斷門檻以 640 調校，建議不改 |
| `twoStage` | true | 關掉就回到 1.8 的單段＋HoopFocus |
| `roiEveryNFrames` | 1 | 每幀都跑籃框 ROI（模型次數加倍）。若分析 FPS 掉到 3 以下改 2 |
| `roiRimWidths` | 7 | ROI 邊長 = 7 框寬（要含籃板紅框和框下 2～3 顆球高） |
| `roiMinSide` | 320 | ROI 最小邊長（原圖像素） |
| `roiShiftUpRimWidths` | 0.8 | ROI 往上偏，框上方球路比框下重要 |
| `roiMergeIou` | 0.3 | 全畫面與 ROI 重疊到這程度視為同一物件，用 ROI 的框 |

### 問題 2：紅框誤判成球

| 參數 | 預設 | 說明與調整建議 |
|---|---|---|
| `ballMaskRects` | 空 | 手動遮罩 `x1,y1,x2,y2;...`。用 `pick_mask.py` 框出紅框取得；框略大於紅框即可，不要蓋到籃框。換拍攝位置要重框 |
| `autoBackboardMask` | false | 籃框正上方 ±0.6 框寬、往上 1.2 框寬自動遮罩。打板球會短暫經過，先用手動遮罩 |
| `staticFrames` | 6 | 同位置連續出現 6 次… |
| `staticMinSeconds` | 1.0 | …而且跨越 1 秒以上，才判為假球（兩個都要成立，避免持球準備被誤殺）。0 幀 = 關閉 |
| `staticRadiusBallWidths` / `staticMinPx` | 0.3 / 3 | 「幾乎不動」的範圍：0.3 個球寬，至少 3 px |
| `staticForgetSeconds` | 8 | 假球位置 8 秒沒再出現就解除 |

### 問題 3：嚴格出手判定

| 參數 | 預設 | 說明與調整建議 |
|---|---|---|
| `strictShots` | true | false = 舊判定 |
| `maxBallSpeedRimsPerSec` | 30 | 防瞬移：相鄰觀測速度上限（框寬/秒）。投籃球約 15～25 框寬/秒；誤把不同物體接成一條就調低到 25，真投籃被切斷就調高到 35 |
| `maxJumpRims` | 8 | 不論間隔多久，一次最多移動 8 框寬 |
| `minRiseFrames` / `minRiseRims` | 2 / 0.5 | 至少連續上升 2 次、總共上升 0.5 框寬。從投籃者背後拍（視角 3）時，球常在頭後面被擋住，露出來時已接近最高點，只看得到最後一小段上升；擋誤判主要靠「框上 N 幀＋同一顆球」，上升門檻不用設高 |
| `minAboveFrames` | 2 | 框上方區域連續 2 幀（8 FPS 下約 0.25 秒）。手機分析 FPS ≥ 12 可改 3 |
| `aboveZoneHalfWidthRims` | 4 | 框上方區域水平 ±4 框寬 |
| `minBelowFrames` | 2 | 框下判定區連續 2 幀 |
| `belowZoneHalfWidthRims` / `belowZoneDepthRims` | 6 / 8 | 框下判定區：水平 ±6 框寬（彈框後往外掉的球也要算到）、深 8 框寬 |
| `netCrossingCountsAsBelow` | true | 同一軌跡穿框進球（進網看不到）可抵框下 N 幀 |
| `rimArrivalCountsAsBelow` / `rimArrivalHalfWidthRims` | true / 1.5 | 從後方拍時球落到框口後被籃網／籃板完全擋住：完成上升＋框上、落到框邊 ±1.5 框寬內再消失也算出手 |
| `makeZoneHalfWidthRims` | 0.45 | 進球的穿框線水平範圍。舊值 0.6 會把擦框外緣落下的球算進 |
| `maxFlightSeconds` | 4.0 | 上升開始到落到框下的最長時間（含在框上彈跳） |
| `minShotIntervalSeconds` | 1.2 | 兩球最短間隔 |
| `maxGapSeconds` | 0.7 | 球追丟超過這麼久就當新的一顆 |
| `requireHandSeparation` / `handSeparationForearms` | false / 1.0 | 可選：上升確認時球要離手腕 ≥ 1 前臂長（沒骨架時不擋） |
| `requireShooterDistance` / `minShooterDistanceRims` | false / 2 | 可選：球員肩膀離籃框水平 ≥ 2 框寬（從正後方拍時水平距離不代表真實距離，該視角別開） |

為什麼「紅框在上、運球在下」不會再被算：出手必須是**同一個追蹤編號**的球依序完成上升、框上 N 幀、框下 N 幀。紅框不動（被靜止過濾或遮罩拿掉），也不會「上升」；運球的球從來沒到框上。兩個物體湊不出同一條軌跡，舊版的「穿框訊號補記出手」在嚴格模式下會被拒絕，紀錄寫「穿框訊號但沒有完整出手軌跡，不計」。

## 用影片測試（電腦）

1. 雙擊 `tools/replay/執行-1.9比較.cmd`（跑 `x06fu.6/進球` 全部影片），或把一支影片／一個資料夾拖到它上面。
2. 每支影片跑兩次：`legacy`（1.8.1 判定）和 `v19`。結果在 `tools/replay/results-1.9/`，最後印出對照表：

   ```
   影片                     正解      legacy        v19
   視角5_位子4_出手6_2-4    6/2   6/3 (+0/+1)  6/2 (+0/+0)
   ...
   legacy: 出手數誤差 …，其中多算 …；進球數誤差 …
   ```
   「多算」就是誤判的出手；比較兩欄的「多算」和誤差總數。
3. 想看每一球為什麼算或不算：打開 `<影片>-v19.json` 的 `log`，會有「框上→框下完整拋物線」「穿框確認進球」「落到籃框高度後被籃網／籃板遮住」「瞬移 …，視為不同顆球」「穿框訊號但沒有完整出手軌跡，不計」等。
4. 調參數：建一個只寫要改的行的檔（例 `my.properties`），命令列 `run_strict.py <影片> 8 my.properties`。確定好再放進 `detection-override.properties` 推到手機。
5. 專門測紅框＋運球：拍一段「不投籃、只在籃下運球 1 分鐘」的影片，正解是 0 投；legacy 欄的出手數就是舊版誤判次數，v19 應該是 0。

手機上：`files/camera-diagnostics.log` 每 2 秒一行 `Strict(1.9) on track=… gate=框上 1/2|… masked=… static=… fakeSpots=…`，可看到假球過濾與出手判定的進度。

## 收集負樣本、讓模型學會紅框不是球

1. 拍或挑幾段有紅框誤判的影片（不同光線、不同角度、遠近都要有；運球、投籃、沒人的空場都可以）。
2. 執行
   `tools\replay\.venv\Scripts\python.exe tools\replay\mine_negatives.py <影片或資料夾> D:\negatives --mask 0.215,0.375,0.245,0.43`
   （`--mask` 用 `pick_mask.py` 取得；不給也會用靜止規則找）。輸出：`images/`、`labels/`（YOLO 格式，其他物件已用現有模型預標，假球那框不寫）、`review/`（紅框 = 被當負樣本的假球，綠框 = 保留的標註）。
3. **一定要人工檢查**：把 `images`+`labels` 匯入 Roboflow / CVAT / labelImg，補上漏標的球員、籃框、真球。漏標的真物件會變成錯的負樣本，讓模型變差。只有紅框、沒有其他物件的畫面，留空的 label 檔即可（純負樣本）。
4. 份量：大約 200～500 張就夠，約佔原訓練集（9,599 張）的 3～5%；太多空畫面會降低真球的召回。
5. 放進 `Basketball detection.v1i.yolov11/train/images` 與 `train/labels`（另挑約 10% 放 `valid/`），從現有權重接著訓練：
   `yolo detect train model=SwishAI-master/train-4/weights/best.pt data="Basketball detection.v1i.yolov11/data.yaml" imgsz=640 epochs=30 batch=8 name=train-5`
6. 用 `mobile-android/tools/export_model.py`（改成讀 `train-5/weights/best.pt`）匯出 ONNX，再依原流程轉 NCNN；先用 `執行-1.9比較.cmd` 確認出手／進球沒有變差才裝到手機。

## 回放結果（2026-12-12，電腦 ONNX FP32、8 FPS、不開骨架；不是手機實測）

10 支有標記的影片（檔名的出手數／進球號碼），App 顯示的「投／進」：

| 影片 | 正解 | 1.8.1 | 1.9.0 |
|---|---|---|---|
| two_score_three_miss | 5/2 | 5/2 | 5/2 |
| two_score_two_miss | 4/2 | 4/2 | 4/2 |
| 視角2_位子2_出手9_3-4 | 9/2 | 9/1 | 9/4 |
| 視角2_位子5_出手4_1-4 | 4/2 | 1/1 | 4/2 |
| 視角3_位子3_出手6_2-6 | 6/2 | 6/0 | 6/3 |
| 視角3_位子4_出手7_2-4-6 | 7/3 | 7/3 | 7/3 |
| 視角3_位子5_出手8_5-8 | 8/2 | 8/2 | 8/2 |
| 視角4_位子4_出手5_1-4-5 | 5/3 | 3/0 | 5/3 |
| 視角4_位子5_出手4_2-4 | 4/2 | 1/0 | 4/2 |
| 視角5_位子4_出手6_2-4 | 6/2 | 6/3 | 6/4 |
| **合計誤差** | | 出手 8／58、進球 10／22 | 出手 0／58、進球 5／22 |

注意：參數是用這 10 支影片調的，結果偏樂觀；這些影片裡也沒有「籃下運球被誤算」的片段，運球誤判只有單元測試（模擬資料）驗證。
進球仍會多算：視角 2、視角 5 擦框外緣落下或從框前掉下的球（2D 畫面上像穿過籃框），屬原本穿框判定的限制。
出手會比 1.8 晚約 0.5～1.5 秒出現在畫面上（要等球落下才確認）。手機實際 FPS、發熱、雙推論耗時要在 A54 上確認：診斷紀錄 `det_cpu` 約為原本的 2 倍屬預期；若分析 FPS < 3，先改 `roiEveryNFrames=2`，再不行改 `cameraLongSide=960`。
