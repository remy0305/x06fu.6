import json
from pathlib import Path
import sys
import cv2
from ultralytics import YOLO

root = Path(__file__).resolve().parent
sys.path.insert(0, str(root / 'BE'))
import app

folder = Path(sys.argv[1])
cap = cv2.VideoCapture(str(folder / 'input.mp4'))
fps = cap.get(cv2.CAP_PROP_FPS)
model = YOLO(str(app.Config.MODEL_PATH))
before = []
def capture(predictor):
    before[:] = predictor.results[0].boxes.data.cpu().numpy().tolist()
model.add_callback('on_predict_postprocess_end', capture)
rows = []
index = 0
settings = [(0.77, 0.25), (0.6, 0.25), (0.5, 0.25)]
states = {str(pair): app.GameStats(fps) for pair in settings}
events = {str(pair): [] for pair in settings}
while True:
    success, frame = cap.read()
    if not success:
        break
    result = model.track(frame, persist=True, verbose=False, conf=0.25, tracker='bytetrack.yaml', imgsz=640)[0]
    after = [(int(box.cls.item()), float(box.conf.item())) for box in result.boxes]
    raw = [(int(box[-1]), float(box[-2])) for box in before]
    rows.append({'frame': index, 'seconds': index/fps, 'raw': raw, 'tracked': after})
    for shot, basket in settings:
        key = str((shot, basket))
        for cls, confidence in after:
            if cls == 4 and confidence >= shot and states[key].register_shot(index):
                events[key].append({'type': 'shot', 'seconds': index/fps, 'confidence': confidence})
            elif cls == 1 and confidence >= basket and states[key].register_basket(index):
                events[key].append({'type': 'basket', 'seconds': index/fps, 'confidence': confidence})
    index += 1
    if index % 200 == 0:
        print(f'Tracking comparison {index}', flush=True)
cap.release()
report = {'raw_basket_frames': sum(any(cls == 1 for cls, _ in r['raw']) for r in rows),
          'tracked_basket_frames': sum(any(cls == 1 for cls, _ in r['tracked']) for r in rows),
          'counts': {key: {'shots': s.shots_attempted, 'baskets': s.baskets_made, 'events': events[key]} for key, s in states.items()}}
(folder / 'tracking-frames.json').write_text(json.dumps(rows), encoding='utf-8')
(folder / 'tracking-report.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
print(json.dumps(report), flush=True)
