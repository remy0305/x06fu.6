# SwishAI 練球小島 1.4.0 驗證

日期：2026-10-19，Asia/Taipei。實機：Samsung Galaxy A54（SM-A5460），Android 16 / API 36。沿用目前 YOLO11n、NCNN FP16 CPU 與既有投籃判定，未替換模型或新增套件依賴。

## 交付

- [1.4.0 APK](../../dist/SwishAI-Android-Island-1.4.0.apk)，102,217,889 bytes，versionCode 19。
- SHA256：`F222A65C4465A944539E1C622B642DBF92798D63B715D4B134BC01AAB1EE90F0`。
- [建置日誌](build-island-1.4.0.log)、[簽章檢查](apk-signature.txt)、[16 KB APK 對齊](apk-alignment.txt)、[權限](apk-permissions.txt)。V2 簽章及 zipalign 檢查通過；未包含 INTERNET 權限。
- 已覆蓋更新到連接的 A54，未解除安裝或清除使用者資料。驗證資料使用獨立測試資料庫，或由測試建立並只清理其自有球員／紀錄／影片。

## 測試結果

| 範圍 | 結果 | 證據／內容 |
|---|---|---|
| JVM 單元測試 | 170 通過，0 失敗 | 原分析回歸、單項／任一／全部目標、暫停計時、首次分界、每日加權命中率、刪除排除、編輯後達標重算 |
| APK 與裝置測試 APK | 建置通過 | Gradle `testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug` |
| Android lint | 0 errors、9 warnings | 現存警告主要為指定方向、備份設定與文字國際化；未建立忽略錯誤的 baseline |
| A54 資料層 | 6 項通過 | 編輯／改歸球員、垃圾桶還原、未滿 30 天不刪除、滿 30 天清除影片、過期不可還原、schema 1→2 保留資料、非法路徑與無效球數拒絕 |
| A54 影片 | 1 項通過 | 真實 MediaCodec 編碼及解碼，橫直來源、暫停片段，540×720 H.264 |
| A54 完整流程 | 3 項通過 | 直式選球員／首頁／目標／歷史／比較；真相機時間目標達成後繼續、休息計時不增加但影片繼續、旋轉、切背景儲存；透過可見控制項編輯→刪除→還原 |
| A54 相機回歸 | 4 項通過 | 模型／預覽就緒、橫直切換、連續開始暫停、骨架與角度偏好、Activity 重建、實際 FPS 取樣 |

14 項裝置測試日誌：[device-island-final.log](device-island-final.log)，72.345 秒，`OK (14 tests)`。最後針對編輯後的實際達標顯示修正，另於最終 APK 重跑編輯／垃圾桶／還原流程：[device-history-edit-final.log](device-history-edit-final.log)，`OK (1 test)`。此為重驗，不另計為不同的第 15 項測試。

## 實機畫面

以下有成績或姓名的畫面是測試建立的示例資料，並非球場投籃結果。測試完成後已清理其自有資料。

- [球員入口](island-roster.png)、[海島球員首頁](island-player.png)、[目標設定](island-goals.png)。
- [直式訓練](island-training-portrait.png)、[暫停但持續錄影](island-training-paused.png)、[橫式訓練](island-training-landscape.png)。
- [歷史合計](island-history.png)、[每輪比較](island-comparison.png)、[結果](island-result.png)、[編輯](island-edit.png)、[垃圾桶](island-trash.png)。

實機截圖發現儲存按鈕會被次要資訊推到下方，已將「暫停／結束並儲存」移至統計正下方，並在裝置測試確認按鈕無需捲動即可看見。每輪比較增加開始時間，避免同日相同名稱難以區分。海島插畫使用專案內的生成素材，素材與完整提示詞見 [美術紀錄](../../docs/ISLAND-ART.md)。

## 錄影與效能

- [相機實錄驗證片](island-training-verification.mp4)、[擷取影格](annotated-video-frame.png)、[影片解析](video-inspection.txt)。測試片為 A54 目前相機畫面，鏡頭畫面偏暗；沒有以此宣稱球路辨識準確率。
- 該片長約 12.99 秒，540×720，H.264 High，平均約 6.62 FPS。最高錄影接收頻率設定 8 FPS，使用真實時間戳；實際幀率隨手機負載改變。影片不錄製環境音。
- 訓練與錄影分開工作，兩者均採最新影格緩衝；錄影畫布與像素陣列重用，減少每幀配置與縮放。
- [短時取樣](live-rate-samples.txt)：骨架／角度開啟約 6.7–8.3 分析 FPS，關閉約 6.3–7.2 FPS。這是不同時間的短樣本，不能由此推論開啟姿勢推論比較快，也不是長時間耗電／熱效能基準。

## 實作界線

- AI 計數、達標提示依當下辨識結果觸發，無法自動知道漏算的球。這次未做新的真實球場標註準確率測試。
- 編輯更新整輪實際成績、每日合計、比較及實際是否達標；原達標提示時間與影片不重寫。達標前分界保留參考；已編輯紀錄不以修改後的總數捏造原始加練分段。
- 暫停在 App 內會繼續錄影；切 App 或鎖屏會結束、封裝與儲存。若系統直接殺死程序或斷電，只能保留最後已寫入統計，尚未封裝 MP4 可能無法播放。
- 30 天期限以系統時間計算。測試使用合成的到期時間參數，未修改手機系統日期；OS 背景工作受節電限制可延後清理，開啟 App 也會清除已到期項目。未滿期限不提早永久刪除。
- 資料僅存在這支手機，卸載或清除 App 資料會移除紀錄與影片。
