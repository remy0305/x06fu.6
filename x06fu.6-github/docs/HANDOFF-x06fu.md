# x06fu.6 籃球 App 交接

更新：2026-12-06。使用者要求實際改好、以證據驗證，不要把未完成說成完成。使用繁體中文。

## 使用者需求

- 在現有 Android App 上製作功能，App 對外名稱為 x06fu.6。先測 APK，日後在 Expo 展示（不是 Expo / React Native 的意思）。
- 一支手機、不同拍攝角度；籃框應自動辨識，不要求手動圈選。先錄影，練完再分析；操作要順暢。
- 球場以使用者草圖的 1～5 方向溝通，App 按五個方向再依距離細分；距離邊界尚待根據影片／球場線提出並確認。熱區以命中率著色，顯示進／投。
- 希望逐球有拿球至離手的秒數、身體姿勢角度、球飛行角度。估計值以小星號表示；位置不確定顯示可能位置，練完可確認修改。每次及歷史趨勢、簡短建議、App 內查看和匯出分享。
- 使用者現在特別指出 https://github.com/chonyy/AI-basketball-analysis 作為計數效果的參考，優先確認出手與進球數；不要擅自解讀成取消其他已談需求。使用者說本地原檔與其為同一脈絡，須尊重並核對，勿因名稱作結論。

## 工作區與現況

- Android：`SwishAI-master/mobile-android`。資料庫及 Android applicationId 維持 `com.swishai.mobile`，以保留既有資料。App 的 label 和首頁標題改為 x06fu.6。
- 原參考程式及權重目前可見於 `basketball-shot-analysis-main/src/run.py` 和 `weights/basket_rim.pt`；另有 `weights/inference_graph/frozen_inference_graph.pb`。已核對該 `.pb` 的 Git blob SHA `45b8a074cc6dadfcfc73a0c6705e7c028dbd0634` 與使用者指定的 chonyy GitHub 原專案完全相同；使用者正確。此本地入口目前採 YOLOv5 + MediaPipe，而連結所載原始碼採 TensorFlow + OpenPose；同一資料夾中的兩套模型各自測試，勿把其結果混為一談。
- 過往紀錄 `.audit/streamlit-runtime.json`：本地程式對兩支範例曾得到 4 投 2 進、5 投 2 進；`.audit/ai-runtime.json` 是另一份 TensorFlow 參考的 25 個分析影格結果。不是新影片或手機的準確率。
- 使用者影片在 `進球/`，檔名的視角、位置、出手數、連字號後的進球序號均已由使用者確認；兩段式檔名代表影片包含兩段。`視角3_位子2_出手13_5-11-13.mp4` 已重新輸出成約 112 秒。資料夾新增四支 `投籃4(3-8).mp4` 到 `投籃7(2-14).mp4`，括號內推測為進球／出手但未確認，應納入新片測試；另有舊範例。桌面另有 `視角5_位子5_出手6_1-5-6.mp4`，尚未納入原 19 支的測試。
- 原始 `run.py` 會清空相對 `runs` 和 `output/traces`；不可直接在使用者原目錄跑。已複製 `run.py`、`basket_rim.pt` 至 `output/reference-baseline/`，只在隔離目錄中執行。`視角2_位子5_出手4_1-4.mp4` 由本地 YOLOv5 入口完整跑完回報 0 投 0 進，見 `output/reference-baseline/result-4shots.json`；檔名為 4 投 2 進。不能把此結果說成 chonyy TensorFlow 原始實測。
- 已自 GitHub 複製 chonyy 原始 `src/utils.py` 等至 `output/chonyy-reference/`，用核對一致的原 TensorFlow 模型與原計數函式編寫 `run_count_reference.py`。OpenPose 目前缺失，測試採原程式的姿勢失敗回退，禁用繪圖，不可當作完整原版；同支影片完整實驗於 2026-12-06 13:50 啟動，結果預計 `output/chonyy-reference/result-full.json`，需確認是否完成及實際內容。

## 手機問題和修改

- 先前在未確認原版基準時覆蓋安裝候選版，是錯誤；使用者說之前約 95% 準確，但測試條件未核對。不要把測試候選版說成可交付或已恢復原版。
- 現有改動：`MainActivity.java` 的相機分析目標解析度改為較高候選；`HoopFocus.java` 在尚未建立籃框時放大上方搜尋；`AnalysisEngine.java` 籃框候選容許間隔從 0.5 秒調至 1.25 秒（對慢速掃描），對應 `HoopConsensusTest.java`；`VideoExporter.java` 減少重複取得 buffer 的操作。單元測試、APK 建置曾成功；但新片仍嚴重漏判，不能稱修好。
- 實驗中曾改成更多全畫面搜尋，但兩片結果不一致，該改動已回退。相機拍螢幕實測約 3～4 FPS；不能把 30 FPS 相機 callback 當成 AI 分析 FPS。籃框小、球追蹤不連續均有證據，但因果仍待驗證。
- 前 19 支影片的手機實測報告：`SwishAI-master/mobile-android/verification-a54/optical-reference-suite/手機實測比較.md`，APK hash `33a88b234e650029cb817fe3af6112ca91f0c106dee540cf13cac552ddec132e`，12 支完整完成，其餘未完成；例子 15 投 3 進 → 4 投 1 進，13 投 3 進 → 0 投 0 進。這是手機拍電腦螢幕，不等於真實球場。起始預覽不能保證全程無遮擋。候選版本 run `20261206-082629` 被檔案總管遮擋，已標無效。
- 測試工具 `tools/optical-reference-suite.py` 保留逐片結果、預覽和逐幀 trace，使用桌面 `output/optical-playback` 等時長副本（所有 19 支的 frame count、FPS 和時長曾核對）。腳本的每筆 APK hash 區分版本；檔名標記是對照，不是逐球人工核實。

## 嚴重資料問題，先保護使用者

- 先前相機自動測試誤用了既有球員，手機生產資料庫在測試期間增加 ID 71～98 共 28 筆，含中斷、已存和一筆當時活躍紀錄。21 筆時間能對上已保存 trace，7 筆尚無足夠證據；不能直接認定全是測試並刪除，也不能清除 App 資料。已向使用者道歉並如實說明。
- 已改 `OpticalReferenceTest.java` 與 `MainActivity.java`：測試採私有 `optical-reference-test.db`，不匯出測試影片到手機相簿。已在手機上跑一支並核對真實 `training.db` 前後 SHA-256 一致；但辨識仍失敗。保留現有紀錄，先繼續逐筆建立證據；任何疑似真實紀錄不要動。
- 使用者的真實 App、影片、球員與相簿資料禁止隨意刪除。若清理僅屬明確辨識出的測試資料，先確認紀錄、資料生命週期與可回復方式，對證據不足者先詢問。
- 停止由該 agent 發起的測試後，手機上仍可能有測試用 `files/offline-reference-input.mp4`；勿以清除所有 App 資料方式處理。

## 接續步驟

1. 查看隔離目錄基準測試是否完成；用當前 `進球/` 影片與人工標籤比較出手、進球、漏算／誤算；核對使用者真正指的原檔與新影片。必要時取 GitHub 原始檔，嚴格區分原 TensorFlow 模型與本地 YOLOv5 模型。禁止未經驗證替換或覆蓋原 App。
2. 使用者有意讓其他 agent 接手：先讀本交接與結果，再核實手機目前是否連線、APK hash、任何仍在執行的程式。`OfflineReferenceTest.java` 已編譯；原片已複製到 App 私有測試空間。逐格測試啟動雖曾被使用者中斷，但 2026-12-06 13:46 確認 instrumentation 仍在手機後台執行，trace 當時到影片時間約 5 秒，尚無結果。先檢查 `files/offline-reference-result.json`、trace 與 active instrumentation，勿重複啟動。此測試只是研究工具，尚不是 App 的練後分析功能。
3. 先以同一原片比較原參考程式、手機錄後逐格及手機實拍，各自記錄耗時、幀率、逐球結果與誤差。對應每球而不只比總數；若缺逐球時間戳先人工標註。保留無法判斷狀態，不以預期數字寫死結果。
4. 依證據決定如何保留流暢錄影及高畫質分析：現有 `AnalysisRecorder` 最高 8 FPS、540×720 且為標註影片，不足以直接保證精準出手時間或球路。不要把模型每秒處理 3～4 幀當成相機 30 FPS。
5. 在準確度有合理證據後，補自動球場校正、五方向與距離的熱區、逐球時間／角度、報告與分享；不要求用戶圈選籃框，不編造低信心測量。各項完成後做單元、完整建置與手機真實測試；實拍螢幕與真球場分開標示。
