# NCNN FP16 CPU 接入正式 CameraX：1.3.9

已建置並安裝至 A54。預設使用 NCNN FP16 CPU（416），停止分析後可切換回 ONNX；ONNX 保留原自動輸入尺寸策略。原 YOLO、MediaPipe、投籃／進球／防重複判斷保留。

## 真正 CameraX 流程的測量

骨架與角度關閉，暖機 5 秒，再觀察 20 秒。此處使用 CameraX 的真實 ImageProxy、RGBA 轉換、旋轉／裁切、最新影格佇列、NCNN、原解碼／進球邏輯和正常畫面疊圖；沒有注入影片影格。

| 次數 | 相機回呼 FPS | 分析 FPS | 疊圖更新 FPS | 回呼→分析完成 | 回呼→疊圖完成 |
|---|---:|---:|---:|---:|---:|
| 1 | 29.55 | 8.13 | 8.12 | 147.8 ms | 160.5 ms |
| 2 | 29.55 | 9.83 | 9.83 | 125.1 ms | 137.6 ms |

**場景限制：目前取得的預覽近乎全黑，未拍到投籃。上述數字可確認相機處理流程與空畫面吞吐量，不能當成投籃場景的最終 FPS，0 投 0 進也不是 5 投 2 進影片的測試結果。** 相機回呼 FPS 不是螢幕面板刷新率；疊圖 FPS 計算每個不同分析結果完成 onDraw 的次數，不是重複重繪數。延遲从回呼入口計時，不宣稱涵蓋相機曝光／感光元件延遲。

## 五投二進的相機重複驗證

**尚未完成。** 必須將 A54 橫放、後鏡頭固定對準電腦的 `two_score_three_miss.mp4`，讓球員與籃框完整入鏡。USB 連線不能代替鏡頭的實際方向，不能以 A/B 檔案回放的 5 投 2 進冒充實際相機結果。

已備好 `tools/camera-test-player.py` 與 `tools/run-optical-camera-test.py`：電腦以原 30 FPS 播放同一支影片，Android 用原 CameraX 接收光學影像，每輪重設統計，連續三輪記錄實際計分。手機不匯入、不錄製、不儲存影片；測試只另存單張預覽及數值日誌。拍攝螢幕仍不等同球場實際投籃。

## 已通過的驗證

- 建置成功，121 個 JVM 測試通過、lint 無錯誤。
- A54：CameraX FPS 測試通過。
- A54：另外 6 個測試通過（正式 NCNN 模型與 ONNX 的高信心球抽樣比對、固定 416 驗證、MediaPipe 呼叫、連續啟停／骨架角度開關／重設／背景恢復、橫直切換、ONNX/NCNN 切換）。
- 近乎全黑的相機場景無法驗證骨架在真人上的對齊或進球穩定性；這些不是本次已通過項目。
- `core-integrity.json` 核對原投籃與進球程式、原模型權重、原 ONNX 與 MediaPipe 模型雜湊未變更。

## APK 與日誌

- 正式更新：`../../dist/SwishAI-Android-debug.apk`（1.3.9），已安裝於 A54。
- 原 ONNX 回復檔：`../../dist/SwishAI-Android-ONNX-1.3.8.apk`。
- `camera-ncnn-results.jsonl`：每個實機測量視窗的原始結果。
- `camera-ncnn-preview.jpg`：相機預覽證據；`shot-trace.jsonl`、`camera-diagnostics.log`：逐幀／狀態證據。
- 每兩秒診斷寫入 backend、416、FPS、疊圖 FPS、回呼至疊圖延遲與投籃／进球數；拔線後仍記錄。
- `native-lifecycle-instrumentation.log`、`live-fps*-instrumentation.log`、`build-1.3.9.log`：實機與建置結果。

正常分析不設定結束時間，按開始後持續運作直到按停止；背景暫停，回前景恢復。自動化測試在量測完後關閉 Activity 是測試清理，不是正式分析模式的自動停止。
