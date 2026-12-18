# 進球判斷可視化

## 電腦一鍵啟動

執行工作區根目錄的 `啟動籃球分析.py`：

```powershell
python 啟動籃球分析.py
```

中文視窗中選「影片分析」會自動啟動前後端並開啟瀏覽器；選「攝影機」會直接打開即時分析。可以選攝影機編號、切換攝影機 Debug、停止服務及查看啟動紀錄。影片 Debug 在網頁設定中切換。關閉啟動視窗會停止它啟動的服務；先前自行啟動的服务不受影響。

若 Windows 已將 `.py` 關聯至 Python，也可以雙擊此檔案。啟動視窗使用 Python 內建 tkinter；若編輯器或目前虛擬環境沒有 tkinter，啟動檔會自動尋找並切換至支援視窗的已安裝 Python，不必先退出虛擬環境。AI 推論仍自動使用原本 BE/.venv311。

直接整合在原 SwishAI，保留 YOLO 與 MediaPipe。網頁分析設定的「進球判斷 Debug」預設開啟，取消後保留一般統計與姿勢資訊。Android 1.1.0 已簡化成單一相機畫面，固定顯示必要框線與判定區域，只保留骨架／角度開關，不再顯示大型 Debug 面板。

影片右側面板显示條件 YES/NO、目前與前一球座標、像素／秒速度、籃框座標、相對座標與狀態轉換時間。綠色點線是計分引擎实际使用的軌跡，黃色軌跡為原姿勢分析的球追蹤。籃框缺少偵測時最多保留一秒，其後禁止計分。

兩端使用相同幾何規則：Entry = Y1 − 0.1 × 框高，Center = Y1 + 0.5 × 框高，Exit = Y2 + 0.1 × 框高；有效 X 範圍是框中心 ± 0.55 × 框寬。相對座標以框寬／高正規化。球必須從上方下降依序穿越三條線；跨線位置由相鄰樣本線性插值。快速球可能同一幀穿越多線，歷史列表保留完整順序。

球側移出區域或反彈上升會顯示 MISS 與原因。球／框追蹤消失或不完整穿越逾時顯示 UNKNOWN，不虛構 MISS。確定失敗數與未判定數不同，命中率沿用進球／出手。判斷結果保留 0.5 秒冷卻；新的穿越必須重新取得上方證據。

桌面 Webcam（在 SwishAI-master 目錄）：

```powershell
.\BE\.venv311\Scripts\python.exe webcam_debug.py --camera 0
# 關閉 debug
.\BE\.venv311\Scripts\python.exe webcam_debug.py --camera 0 --no-debug
```

Python 的預設設定為 `Config.DEBUG_VISUALIZATION = True`。Android 相機沿用 AnalysisEngine 與 ShotDebug 進球引擎，手機的影片匯入／錄影／匯出入口已移除；桌面 Webcam 與上傳影片仍共用 GameStats、BasketTrajectory 及 AnalysisOverlay，功能保留。

驗證：Python unittest、Android JVM 測試與 lint／APK 編譯、網頁 lint／build、實際影片的 YOLO + MediaPipe + H.264 與預覽測試。實體手機與桌面 Webcam 硬體需要在裝置上確認。

刪除後的必要資產仍在：YOLO best.pt、Android basketball.onnx、MediaPipe pose_landmarker_lite.task、Python 3.11 runtime。不要刪除 basketball-shot-analysis-main/.python311：現有 BE/.venv311 仍使用這個 Python 主程式。
