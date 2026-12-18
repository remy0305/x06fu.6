# x06fu.6 — AI 智慧投籃訓練系統

用一支手機架在場邊，即時辨識籃球、籃框與投籃者，自動記錄出手數、進球數、命中率與出手位置。

## 資料夾

| 資料夾 | 內容 |
|---|---|
| `mobile-android/` | Android App（Java、CameraX、NCNN／ONNX YOLO11n、MediaPipe Pose），目前 1.13.0 |
| `BE/` | 電腦端分析伺服器（FastAPI），iPhone 上傳影片用；`v19_engine.py` 直接使用 Android 的判斷程式 |
| `mobile-expo/` | iPhone 版（Expo Go），上傳影片給電腦分析 |
| `FE/` | 網頁前端 |
| `training/` | 模型訓練結果（`weights/best.pt`、曲線圖、results.csv） |
| `mobile-android/tools/replay/` | 用影片回放測試判斷準度（`ReplayStrict.java`、`score_strict.py`） |
| `demo-video/` | 展示影片的產生程式（OpenCV＋cairo）與四球追蹤資料 |
| `docs/` | 開發進度、測試結果、限制說明 |

## 主要做法

- **兩段式偵測**：640 整張追蹤＋1920 高解析原圖裁出籃框與球附近區域再偵測；自動使用超廣角鏡頭（A54 104°）。
- **擋假球**：同位置靜止超過 1 秒的「球」忽略（籃框、籃板紅框）；防瞬移。
- **嚴格出手判斷**：同一顆球依序「上升 → 籃框上方 → 籃框下方」才算出手；依實際分析速度自動調整幀數。
- 所有門檻在 `mobile-android/app/src/main/assets/detection.properties`，可調、可用影片回放驗證。

## 測試結果（電腦回放 10 支標記影片，58 投 22 進）

| 條件 | 出手數正確 | 進球數誤差 |
|---|---|---|
| 舊版 1.8.1，近距離 | 50／58 | 10 |
| 1.9～1.12，近距離 | 58／58 | 5 |
| 1.12，遠距離（籃框 11～15 px） | 56／58 | 5 |
| 1.12.2，遠距離，每秒 3.5 張（手機實際速度） | 51／58 | — |

限制：參數用同一批影片調整，結果偏樂觀；手機實際速度下遠距離仍會漏球。詳見 `docs/進度-Claude-20261215.md`。

## 建置（Windows）

1. `mobile-android/tools/setup-android.ps1` 安裝 JDK／Android SDK（放在 `.tools/`，不進版控）。
2. 執行 `mobile-android/執行-建置安裝-1.13.0.cmd`（單元測試 → 建置 → 備份手機資料 → 安裝）。

iPhone：執行 `start-iphone.cmd`。需要 Expo 帳號時，把 token 放在根目錄 `expo-token.txt`（已列入 `.gitignore`，不要上傳）。

## 未放進這個版本的東西

原始投籃影片、測試輸出、舊版備份、建置工具、競賽文件與個人資料，都留在原本的電腦資料夾。
