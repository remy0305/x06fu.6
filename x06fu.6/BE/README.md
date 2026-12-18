# SwishAI 分析後端

這是主專案的子組件，完整說明請看 [中文總說明](../README.md)。

| 項目 | 說明 |
|---|---|
| 專案名稱 | SwishAI 分析後端 |
| 專案類型 | 網頁／電腦 |
| 一句話功能 | 接收影片，由電腦執行投籃追蹤與特效分析。 |
| 程式語言 | Python |
| 主要框架 | FastAPI、Uvicorn、Ultralytics、OpenCV |
| AI／Computer Vision 技術 | YOLO11 物件偵測、ByteTrack、投籃規則 |
| 模型 | 使用者 train-4/weights/best.pt，YOLO11n 五分類 |
| 辨識目標 | 0=Ball、1=Ball in Basket、2=Player、3=Basket、4=Player Shooting |
| 輸入 | 前端上傳的影片 |
| 輸出 | 標註 MP4、統計與處理進度 |
| 是否可直接執行 | 已完成真實影片 YOLO／MediaPipe／H.264／JSON 分析及 API 驗證 |

## 安裝方式

本機已安裝必要套件，以下用於重新安裝：

```text
.\.venv311\Scripts\python.exe -m pip install -r requirements-runtime.txt
```

## 啟動方式

```text
.\.venv311\Scripts\python.exe -m uvicorn app:app --host 127.0.0.1 --port 8000
```

## 已知問題或限制

先取得原五類權重；預設 basketball_training/yolo11s_5classes/weights/best.pt，或設定 SWISHAI_MODEL_PATH。

## 模型改進建議

先沿用原模型／功能，詳細的重新訓練必要性、候選模型與速度／硬體利弊請看 [主專案模型建議](../README.md)。本組件若不執行 AI，就不需要在這裡訓練或更換模型。

原說明保留在 [README-original.md](README-original.md)。
