# Expo 遷移驗證狀態

2026-11-22 更新：iPhone 已新增 Expo Go 影片分析入口，Windows 電腦執行模型。使用方式見 README；下列 10 月紀錄為當時的 Android 遷移狀態。

日期：2026-10-20。使用者改為先完成原生 APK，Expo 暫緩。Expo Android 開發 APK 已建置、獨立安裝並顯示海島球員首頁；尚未進行 Expo 訓練流程實機驗證。原生 1.5.0 本日已安裝並通過 17 項實機測試，詳見 `../mobile-android/verification-court-1.5.0/REPORT.md`。下列原有建置進度與未連線敘述為先前狀態，以本段及實際建置記錄為準。使用者沒有 iPhone。

## 已完成

- 官方 blank TypeScript 範本，Expo SDK 58.0.16、React Native 0.88.0；`expo install --check` 通過。
- `npm run typecheck` 通過。
- `npm run lint` 通過，0 errors、0 warnings；導航使用 Expo Router，頁面位於 `src/app/`。
- `npm test`：9 項通過，0 失敗。包含目標任一／全部／未設定、非法輸入、日期、加權成績、球員隔離、原生計數上限、SQLite 紀錄編輯、30 天前不可清理、還原、到期刪除影片與逐球座標、非法影片路徑保留資料、外鍵、引擎檔案雜湊與獨立 App 識別碼。
- 導航整合後的 `npm run export:check` 已成功產生 Android（1318 模組）／iOS（1324 模組）Hermes 程式包。這不代表 iOS AI 或原生簽署建置完成。
- Expo 自動連結已識別 `swish-training` 原生模組。
- 46 個原生程式、資源、模型與函式庫檔案快照，測試確認與保留的 Android 原始檔相同。原始 APK 雜湊維持原值。
- 海島主畫面、原生海島圖示、資料庫 schema 3、Android／Expo 私有影片目錄接線已建立。

## 目前建置

Android arm64 開發版正在建置，最終結果以 `build-android.log` 為準，尚未宣告 APK 建置成功。首次嘗試遇到 Windows Ninja 260 字元路徑限制，已在 Expo 設定外掛縮短 C++ 暫存目錄並設定 `CMAKE_OBJECT_PATH_MAX=240`；已單獨驗證 CMake 會將過長來源路徑轉成雜湊，目前重建中。

## 驗證限制

- 沒有連接手機；Expo 新宿主的相機、NCNN／MediaPipe、C++ 共用函式庫、資料庫跨 JS／Java 同步、旋轉、錄影與背景儲存尚未做實機驗證。
- UI 已通過型別與打包檢查，尚未在原生裝置逐畫面檢視。
- 原 Android 1.4.0 曾在 A54 測試通過，1.5.0 曾通過 186 JVM 測試；這些不是 Expo 的實機驗證。
- iOS 沒有原生 AI 實作，訓練按鈕停用。沒有 iOS 原生建置或簽署測試，也未執行 EAS 雲端建置。
- npm audit 有上游 braces、node-forge、uuid 等依賴通報，包含開發／建置工具鏈；目前所查 braces 3.0.3、node-forge 1.4.0 尚無更新發布版。沒有以強制降級 Expo 作為修補。發布前需重新檢查。

## 原 APK

| 版本 | SHA256 |
|---|---|
| 已實機測試海島版 1.4.0 | `F222A65C4465A944539E1C622B642DBF92798D63B715D4B134BC01AAB1EE90F0` |
| 待實機測試出手點版 1.5.0 | `123D71058F15E4EF1B1C14BA237D73371FC2CB58D04B7EB10BBBAE7A3552E969` |
