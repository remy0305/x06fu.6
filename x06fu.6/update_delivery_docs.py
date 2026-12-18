from pathlib import Path
import json
root=Path(__file__).resolve().parent
workspace=root.parent
overview=workspace/'README.md'
text=overview.read_text(encoding='utf-8-sig')
marker='2026-10-04 SwishAI 更新'
if marker not in text:
    lines=text.splitlines(True)
    lines.insert(1,'\n> **2026-10-04 SwishAI 更新**：已完成 YOLO11n 電腦影片視覺化、MediaPipe 姿勢／角度、Android 本機相機 App 與可安裝 APK。請看 [最新中文說明](x06fu.6/README.md)、[Android 安裝](x06fu.6/mobile-android/README.md)、[清理與備份](x06fu.6/WORKSPACE-CLEANUP.md)。其餘原盤點敘述是 2026-10-01 的歷史驗證，SwishAI 狀態以新版文件為準。\n\n')
    text=''.join(lines)
text=text.replace('| [SwishAI](x06fu.6/README.md) | 網頁＋電腦 | 投籃追蹤與特效影片 | 自訂 5 類 YOLO11s（缺檔） | 影片 | 預期標註 MP4、統計 | **部分**：前後端／上傳成功，缺原權重 |',
    '| [SwishAI](x06fu.6/README.md) | 電腦＋Android | 偵測、球路、姿勢與角度 | YOLO11n／ONNX＋MediaPipe | 影片／手機相機 | H.264、JSON、APK | **電腦實測與 APK 建置通過**；手機實機待驗證 |')
overview.write_text(text,encoding='utf-8')
assessment='''# SwishAI Android 部署實作評估（2026-10-04）

已從原 YOLO11n 權重匯出動態 ONNX，沒有重新訓練；320／480／640 輸入與 PyTorch 的數值比對通過。實際輸出是 [1,9,N]，類別對應、RGB letterbox、NMS、補邊／缩放還原均有程式與測試。原名稱為數字，語意對應依附帶標註圖及原程式核對。

SwishAI 沒有原手機子架構，所以新增獨立 CameraX／ORT Android／MediaPipe 原生 App，保留電腦 FE／BE。已有可安裝測試 APK，內含 ONNX 與 Pose Lite 模型，不依賴後端或雲端 API。

相機最新影格、骨架／三種角度、統計、影片選取、本機 JSON 與標記 H.264 輸出已串接。先完成 APK 建置、JVM 規則與 decoder tests、Lint，以及主機 ONNX 推論數值驗證；沒有 Android 裝置／模擬器，所以 JNI、相機對齊、權限、錄影、FPS／熱量仍待實機。沒有宣稱固定 FPS。

電腦 CPU 速度不能當 A54 實測速度；縮小模型輸入也可能降低小球召回。二維角度受拍攝方向影響，側面且肩肘腕可見較適合量測。仍需人工標記多球／多人、投籃結果及角度真值才能量化準確度。

安裝、模型設定、建置與 ADB 測試：[手機 README](mobile-android/README.md)。數值比對：[model-verification.json](mobile-android/model-verification.json)。原始模型、訓練結果、影片與其他獨立專案都保留，清理見 [WORKSPACE-CLEANUP.md](WORKSPACE-CLEANUP.md)。

架構參考：[CameraX 最新影格](https://developer.android.com/media/camera/camerax/analyze)、[座標轉換](https://developer.android.com/media/camera/camerax/transform-output)、[MediaPipe Pose Android](https://ai.google.dev/edge/mediapipe/solutions/vision/pose_landmarker/android)、[ONNX Runtime Android](https://onnxruntime.ai/docs/install/)。
'''
(root/'MOBILE-ASSESSMENT.md').write_text(assessment,encoding='utf-8')
activity=root/'mobile-android/app/src/main/java/com/swishai/mobile/MainActivity.java'
text=activity.read_text(encoding='utf-8')
text=text.replace('r.put("result",s.outcome);r.put("release_time",',
    'r.put("result",s.outcome);r.put("release_method",s.releaseMethod==null?JSONObject.NULL:s.releaseMethod);r.put("release_time",')
activity.write_text(text,encoding='utf-8')
for name in ('mobile-android/app/src/main/assets/model-config.json','mobile-android/model-verification.json'):
    path=root/name;data=json.loads(path.read_text(encoding='utf-8'))
    data['class_mapping_basis']='Existing project mapping checked against training validation label images; source class names are numeric; no data.yaml supplied.'
    path.write_text(json.dumps(data,ensure_ascii=False,indent=2),encoding='utf-8')
print('Updated Chinese entry points, historical overview, model mapping provenance and release-method export.')
