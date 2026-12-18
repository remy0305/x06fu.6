# AI 籃球投籃分析示範影片

輸出：`AI投籃分析示範_投籃2-4.mp4`（1920×1080、30 FPS、H.264、原始現場聲音）

重做步驟（需 Python 3、opencv-python、numpy、onnxruntime、pycairo、ffmpeg、Noto Sans CJK TC 字型）：

1. 把 `投籃(2-4).mp4` 複製成 `src.mp4`，模型路徑改成 `SwishAI-master/mobile-android/app/src/main/assets/basketball.onnx`（在 detect.py 內）。
2. `python detect.py` → `det.json`（每一幀整張畫面＋左側裁切各偵測一次）
3. `python track.py` → `四球追蹤.json`（依人工核對的出手時間追蹤球心）
4. `python render.py` → `silent.mp4`
5. `ffmpeg -i silent.mp4 -i src.mp4 -map 0:v -map 1:a -c:v copy -af apad -c:a aac -b:a 192k -shortest out.mp4`
