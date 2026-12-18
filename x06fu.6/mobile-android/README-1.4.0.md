# SwishAI 練球小島 · Android 1.4.0

以海島籃球場為視覺主題的個人訓練 App。同一支手機可建立多位球員，一次選一位訓練；本機 AI 自動記錄出手與進球，並保存帶軌跡、當下統計的無聲影片。

安裝檔：[SwishAI-Android-Island-1.4.0.apk](dist/SwishAI-Android-Island-1.4.0.apk)。Android 8.0 以上，arm64-v8a 與 x86_64。可覆蓋更新，無需解除安裝；資料與影片保存在 App 私有空間，不需網路或雲端帳號。

## 操作流程

1. 開啟 App：直式選擇今天訓練的球員，沒有球員時先新增姓名／暱稱。
2. 球員首頁：查看今日已完成輪數、出手、進球、命中率；可設定目標或查看歷史成績。
3. 目標：可設定出手數、進球數、訓練分鐘，單項或多項皆可；多項可選「任一達成」或「全部達成」。全部留空即自由訓練。
4. 按「開始訓練」，允許相機。模型與預覽就緒後自動開始 AI 分析及錄影。訓練畫面隨手機旋轉。
5. 達標時響提示音並顯示提醒，繼續加練；保留首次達標的時間與成績分界，不會自動結束。提示音依手機媒體音量播放。
6. 「暫停訓練」只暫停 AI 與訓練計時，影片繼續錄下休息，影片標示暫停中；「繼續訓練」恢復同一輪。
7. 「結束並儲存」儲存這一輪，開啟結果；返回球員首頁／切換球員時自動儲存。切到其他 App 或鎖屏也會結束訓練與錄影並儲存，不會在背景持續使用相機。
8. 下次回到 App 時可查看結果，再開始新一輪。旋轉不會重設成績。

## 結果、歷史與編輯

- 每輪顯示當次目標、實際出手／進球／命中率、實際訓練時間、達標狀態、達標前／後加練及影片回放。
- 歷史按日期彙整，可點日期看當日各輪，支援同一球員「不同日期合計」與「不同次訓練」比較。每輪以開始時間區分。
- 每日命中率是總進球 ÷ 總出手，不是各輪命中率的簡單平均。
- 編輯可修改名稱、備註、日期、所屬球員、實際出手、進球和訓練時間；進球不可大於出手。修改後每日合計與比較會更新。
- 原始目標、首次達標分界與影片不會因編輯重寫；已編輯的整輪成績與原始 AI 參考會明確標示。
- 刪除移入垃圾桶，紀錄與影片一起保留 30 天，不計入統計；期限內可還原。滿 30 天後由 Android 背景排程清除，也會在開啟 App 時清理。排程執行可能受系統節電延後，未滿 30 天不會提早刪除。

## 錄影與資料保護

AI 分析與錄影使用不同執行緒，各自只保留最新待處理影格，避免無限排隊。分析仍使用原 NCNN FP16 CPU／YOLO11n 模型，沒有改動投籃與進球判定；骨架與角度可選擇開啟。錄影以最高 8 FPS、固定 540×720 畫布保存 H.264 MP4，實際幀率依手機負載而定；橫直旋轉時以等比例留邊呈現，避免中途更改編碼尺寸破壞影片。錄影中的辨識標示採最近一次完成的分析結果。

每次計數改變及訓練時間更新會寫入 SQLite。正常離開會完成 MP4 封裝並儲存；若系統強制終止或斷電，會保留最近已寫入的成績為「中斷保留」，尚未封裝的影片可能無法播放。錄影失敗會結束本輪並保留成績，避免繼續產生沒有影片可核對的訓練。

AI 計數及達標提示以辨識到的結果為準，不能自動知道漏掉的球。需要時回看影片核對後再編輯。卸載 App／清除 App 資料會一併移除本機紀錄與影片。

## 建置與測試

完整建置（使用既有工具與模型）：

```powershell
powershell -ExecutionPolicy Bypass -File .\build.ps1
```

純 Java／Android 修改可使用現有 Gradle：

```powershell
$env:JAVA_HOME = "$PWD/.tools/jdk"
$env:ANDROID_HOME = "$PWD/.tools/sdk"
$env:GRADLE_USER_HOME = "$PWD/.tools/gradle-home"
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
& .\.tools\gradle-8.9\bin\gradle.bat --offline --no-daemon testDebugUnitTest assembleDebug assembleDebugAndroidTest lintDebug
```

主要新增來源：`IslandHomeActivity`、`IslandUi`、`TrainingGoal`、`TrainingProgress`、`TrainingStats`、`TrainingStore`、`TrainingHistoryActivity`、`TrainingCleanupJob`、`AnalysisRecorder`。錄影仍使用既有 `VideoExporter`，補強其編碼器資源收尾。SQLite schema 1 → 2 升級保留既有資料。沒有新增套件依賴。

本次證據與限制：[1.4.0 驗證報告](verification-a54/island-1.4.0/REPORT.md)。插畫來源與最終提示詞：[美術素材紀錄](docs/ISLAND-ART.md)。先前模型與演算法說明保留於 [1.3.12 文件](README-1.3.12.md)。
