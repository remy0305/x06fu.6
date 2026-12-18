# 手機相機流程修復紀錄（1.1.0）

## 已確認的程式原因與證據限制

修改前的相機預覽只在開始分析時綁定。`stopAnalysis()` 呼叫 `provider.unbindAll()`，所以手動停止會連同預覽一起移除。錄影編碼執行在 `process()` 的同一個推論工作內；`VideoExporter` 的編碼器初始化、取不到輸入緩衝區、YUV 輸入不支援或 MP4 收尾錯誤，會一路進入 `failSession()` → `stopAnalysis()` → `unbindAll()`。因此分析或錄影錯誤可以確定地導致相機預覽消失，而非僅修改按鈕文字可以解決。

原本的開始流程也會重新建立兩個 MediaPipe 實例。重複開始、背景返回、旋轉都會觸發模型重建及相機重綁；初始化只捕捉 Exception，沒有處理本機元件載入錯誤。介面還提供影片選擇器與文件匯出器，它們會切換 Activity 並觸發停止流程。

ADB 查詢沒有連接任何裝置；工作區只有建置與桌面服務紀錄，沒有使用者那次的 Android logcat、ANR 或 tombstone。因此**不能確認那次是否為整個 App 崩潰，或是哪個編碼／原生元件錯誤觸發了停止**。以上是已驗證的程式路徑；不是宣稱已取得 A54 崩潰根因。

## 實作修正

- 相機預覽與推論分離，取得權限後自動顯示預覽。開始／停止不重新綁定相機，停止保留預覽與統計。
- 移除 MainActivity 的影片匯入、錄影編碼、檔案保存、分析紀錄與匯出流程。舊模型、進球／姿勢分析核心和電腦版保留。
- 模型只初始化一次，在單一背景執行緒載入及推論；載入期間禁止開始。失敗顯示原因及重試。
- CameraSession 限制開始条件並以工作代號拒絕停止／重設／背景前的舊結果；不建立多個推論執行緒。
- CameraX KEEP_ONLY_LATEST，不累積待分析影格；採 320 YOLO 輸入、最高 10 Hz，顯示實際完成 FPS。
- 每個 ImageProxy 無論成功、跳過、失敗都關閉。Bitmap 在 finally 釋放。YOLO 輸入陣列與直接緩衝区重複使用。
- MediaPipe 不在每次開始時重新建立。骨架與角度都關閉時停用姿勢推論；若只關閉骨架、仍顯示角度，繼續推論以取得必要關節。
- 切背景停止分析並釋放相機，統計保留；回前景恢復預覽，使用者再按開始。旋轉清除舊座標軌跡、更新共用 ViewPort 後重綁。
- FrameMapping 保留 CameraX 的 ImageProxy 裁切＋旋轉和 PreviewView 輸出轉換，框、中心、軌跡與骨架全部使用同一個矩陣。
- 顯示完整可靠人體關節；自動選擇靠近球或明顯抬起的投籃側手臂。兩側或人物無法區分时不顯示假角度。
- UI 不放大型 Debug 面板；統計與角度放在預覽外。畫面只疊加球／框、短軌跡、三線有效區域及骨架。

## 角度定義

手肘內角是肩膀—手肘—手腕的內角（0～180°）。前臂仰角是手肘指向手腕相對畫面水平線的仰角，向上為正、向下為負（−90～90°），不等於球的飛行角度。兩者都是二維畫面估計。

完整三關節信心至少 0.6 且座標有限，才計算角度。可靠離手證據成立時，保留該瞬間的手肘／前臂角度至下一次投籃或重設。球路角度另由原有離手後連續球軌跡估計，若顯示則明確標示「畫面中的估計角度」；無法確認離手或球路時顯示「無法確認」。

## 已執行的驗證

| 檢查 | 結果 | 能证明的範圍 |
|---|---|---|
| Android JVM 測試 | 46 項通過 | 進球／未進／去重、三段已存影片偵測重播、狀態機、開始條件、20 次連續啟停、背景返回、舊工作失效、開關邏輯、遮擋／缺框／可靠角度 |
| APK、裝置測試 APK、lint | 通過 | 編譯、資產打包、Java／Android API 及靜態檢查 |
| 電腦版與三個模型 SHA256 | 修改前後一致 | BE、FE 主要分析檔及 PT／ONNX／Pose 模型沒有改動 |
| ADB 裝置查詢 | 空清單 | 未連接 A54，無法收集它的錯誤紀錄 |
| CameraLifecycleTest | 已編譯，未執行 | 已備妥真實相機啟停、10 次連續重啟、兩開關、重設、背景返回的裝置測試 |
| FrameMappingTest | 已編譯，未執行 | 已備妥使用 CameraX 真正 factory 與映射流程的裁切、0／90／180／270°、鏡像測試 |

**建置成功不代表 A54 實機測試成功。** 尚未驗證 A54 權限對話框、實際預覽、ORT／MediaPipe JNI、取景對齊、FPS、溫度及電量。

## 實機測試與日誌

1. 用 `dist/SwishAI-Android-debug.apk` 更新安裝（同一簽章，通常不必先移除）。
2. 初次允許相機；先確認未開始分析時已有穩定預覽，模型未完成前按鈕不可按。
3. 拒絕權限時應留在原畫面顯示原因，按重試可以重新授權或開啟 App 相機設定。
4. 開始／停止連續操作十次；停止仍有預覽、統計保留。停止期間不計分。
5. 分別切換骨架、角度；全部關閉仍有球／框分析。兩者關閉後 Pose 推論不再執行。
6. 重設統計應立刻歸零。切到桌面再回來應自動恢復預覽，統計保留，再開始可繼續分析。
7. 用同一球完整穿越測試進球只增加一次；遮擋或證據不足顯示無法確認；旋轉手機檢查線、框與關節對齊。

每次載入模型、授權、相機綁定、開始／停止、重設、背景／旋轉與錯誤都寫入 logcat（SwishAI）及內部檔案 `files/camera-diagnostics.log`，超過 512 KB 輪替。這是診斷日誌，不會保存影片或新增歷史頁面。

在 mobile-android 目錄，連接允許 USB 偵錯的手機後可取得：

```powershell
.\.tools\sdk\platform-tools\adb.exe logcat -d -s SwishAI AndroidRuntime
.\.tools\sdk\platform-tools\adb.exe shell run-as com.swishai.mobile cat files/camera-diagnostics.log
```

裝置測試：

```powershell
.\.tools\sdk\platform-tools\adb.exe install -r dist/SwishAI-Android-debug.apk
.\.tools\sdk\platform-tools\adb.exe install -r dist/SwishAI-Android-test.apk
.\.tools\sdk\platform-tools\adb.exe shell pm grant com.swishai.mobile android.permission.CAMERA
.\.tools\sdk\platform-tools\adb.exe shell am instrument -w -e class com.swishai.mobile.CameraLifecycleTest,com.swishai.mobile.FrameMappingTest com.swishai.mobile.test/androidx.test.runner.AndroidJUnitRunner
```
