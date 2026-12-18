# SwishAI 練球小島 · Expo 遷移

## iPhone 使用方式

1. Windows 電腦雙擊上層的 `start-iphone.cmd`，等模型載入並出現 Expo QR Code。新電腦需要 Node.js 24 和 Python 3.11，首次啟動需連網安裝套件。
2. iPhone 安裝 Expo Go，與電腦連同一個 Wi-Fi，用內建相機掃碼。若 iOS 詢問「區域網路」，請允許。
3. 在「照片」選投籃影片，按分享 →「儲存到檔案」。進入練球小島，新增或選取球員，按「選影片做 AI 分析」並選檔。
4. 等待結果出現在「每輪紀錄」，點「查看這輪結果」可播放含 AI 骨架和軌跡的影片。成績依匯入日期歸檔，訓練時間取實際分析片段長度。若離開畫面，回到同一球員的影片分析頁即可接續。

模型在電腦上執行，每部影片最多分析前 3 分鐘。iPhone 的即時相機訓練與球場出手點尚未移植。分析電腦位址預設取自 Expo 開發伺服器；若選到虛擬網卡，請改填電腦 Wi-Fi 的 IPv4 位址，例如 `http://192.168.1.10:8000`。可用 iPhone Safari 開啟該位址的 `/health` 確認連線。

## 保留的 Android 版本

- `../mobile-android/dist/SwishAI-Android-Island-1.4.0.apk`：已做 A54 實機測試。
- `../mobile-android/dist/SwishAI-Android-Court-1.5.0.apk`：增加球場出手點，完成電腦建置，尚未做真機／球場驗證。
- 原 Android 專案、上述 APK 及使用者原有 App 資料都不會由 Expo 工程覆寫。
- Expo Android 識別碼為 `com.swishai.island.expo`，原版為 `com.swishai.mobile`，可同時安裝。兩個 App 的私有資料分開；目前沒有跨 App 匯入功能。

## 已實作

共用 TypeScript 介面：直式選一位球員、球員新增／改名、今日成績、目標設定（出手／進球／時間、任一或全部）、每日及每輪進步比較、結果與達標前後分界、紀錄編輯、30 天垃圾桶與還原、原始出手位置圖、私有訓練影片播放。沒有填入示範成績。

Android 本機模組直接編譯原生引擎快照，包含 CameraX、YOLO／NCNN／ONNX、MediaPipe、校正與出手點、目標提示音、達標後繼續統計、休息仍錄影、背景結束儲存。訓練畫面仍沿用原生版本，支援隨手機旋轉；離開後回到共用介面。JS 與原生程式讀寫同一個 schema 3 SQLite 資料庫。

`modules/swish-training/android/engine/SOURCE.json` 記錄每個原始檔及模型的 SHA256。快照讓單獨上傳 Expo 專案建置時不會漏掉外部模型。修改原生引擎時，先在原 Android 專案完成驗證，再執行 `npm run sync:android` 更新快照；不要在兩處各自修改判定邏輯。

## 開發

需要 Node.js 24、JDK 17，以及 Expo SDK 58 所需 Android SDK 37／Build Tools 37／NDK 27.1.12297006。首次原生建置會下載 Gradle 與相關依賴。

```powershell
npm ci
npm run typecheck
npm test
npm run android
```

此 Windows 工作區已有工具鏈，可在 PowerShell 先設定（只影響目前視窗）：

```powershell
$env:JAVA_HOME = (Resolve-Path ../mobile-android/.tools/jdk).Path
$env:ANDROID_HOME = (Resolve-Path ../mobile-android/.tools/sdk).Path
$env:GRADLE_USER_HOME = Join-Path (Resolve-Path ../..) '.swish-gradle'
$env:SWISH_NATIVE_BUILD_ROOT = Join-Path (Resolve-Path ../..) '.swish-cxx'
$env:PATH = "$env:JAVA_HOME/bin;$env:PATH"
npm run android
```

`npm run android` 建置並安裝自訂開發版；`npm start` 啟動 Metro。必須使用開發版，Expo Go 不含本機 AI 模組。更新原生模組或模型後需重新建置 APK。

```powershell
npm run export:check
```

這只檢查 Android／iOS JavaScript 與 Hermes 程式包，不能代替 APK／iOS 原生建置、真機相機或準確度測試。

Expo 設定外掛 `plugins/withSwishAndroid.cjs` 維護 Java 17 desugaring、64 位 ABI、原海島向量圖示與 C++ 函式庫打包設定。不要在 Gradle 建置進行時執行 prebuild 或更新引擎快照。

Windows 使用上面的短 C++ 暫存路徑，避免 Ninja 260 字元限制。Expo SDK 58 的 prebuild 預設會重建原生目錄；調整設定時使用 `npx expo prebuild --platform android --no-install --no-clean` 保留建置快取。

## 尚未完成

- Expo Android 新宿主內的真機訓練、旋轉、暫停錄影、達標音效、返回同步與資料保存驗證。原版 A54 測試不等於 Expo 版測試。
- iOS 的離線即時相機、手機端模型推論與球場定位。Expo Go 可使用上方影片分析流程。
- iOS 原生工程建置、簽署及實機驗證；此 Windows 工作環境沒有 Xcode，使用者目前沒有 iPhone。
- iOS 30 天到期清理目前在啟動／回到 App 時執行；沒有背景清理工作。
- 沒有發布到商店或執行 EAS 雲端建置。`eas.json` 只是開發／預覽設定。

詳細驗證及建置結果見 [MIGRATION-STATUS.md](MIGRATION-STATUS.md)。Expo 安裝時的 npm audit 有上游依賴通報，部分尚無已發布修補版；未用 `audit fix --force` 降級 Expo。

官方參考：[開發版](https://docs.expo.dev/develop/development-builds/introduction/)、[原生模組](https://docs.expo.dev/modules/overview/)、[SQLite](https://docs.expo.dev/versions/latest/sdk/sqlite/)。
