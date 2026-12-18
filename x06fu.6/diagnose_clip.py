"""Collect raw detections before ByteTrack and compare counting thresholds."""
import csv
import json
from pathlib import Path
import shutil
import sys
import time
import cv2
from ultralytics import YOLO

root = Path(__file__).resolve().parent
sys.path.insert(0, str(root / 'BE'))
import app

def main():
    source = Path(sys.argv[1]).resolve()
    output = root / 'diagnostics' / source.stem
    output.mkdir(parents=True, exist_ok=True)
    preserved = output / 'input.mp4'
    if not preserved.exists():
        shutil.copy2(source, preserved)
    cap = cv2.VideoCapture(str(preserved))
    fps = cap.get(cv2.CAP_PROP_FPS)
    total = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    limit = total
    if '--seconds' in sys.argv:
        limit = min(total, int(float(sys.argv[sys.argv.index('--seconds')+1])*fps))
    model = YOLO(str(app.Config.MODEL_PATH))
    settings = [(0.77, 0.25), (0.6, 0.25), (0.5, 0.25), (0.4, 0.25), (0.5, 0.15), (0.5, 0.1)]
    stats = {str(pair): app.GameStats(fps) for pair in settings}
    events = {str(pair): [] for pair in settings}
    maxima = {i: {'confidence': 0, 'frame': None} for i in range(5)}
    rows = []
    started = time.perf_counter()
    frame_idx = 0
    while frame_idx < limit:
        ok, frame = cap.read()
        if not ok:
            break
        result = model.predict(frame, conf=0.05, imgsz=640, verbose=False)[0]
        boxes = result.boxes.data.cpu().numpy()
        for x1, y1, x2, y2, conf, cls in boxes:
            cls = int(cls)
            rows.append([frame_idx, round(frame_idx/fps, 3), cls, float(conf), float(x1), float(y1), float(x2), float(y2)])
            if conf > maxima[cls]['confidence']:
                maxima[cls] = {'confidence': float(conf), 'frame': frame_idx, 'seconds': frame_idx/fps}
                if cls in (1, 4):
                    cv2.imwrite(str(output / f'best-class-{cls}.jpg'), result.plot())
        for shot, basket in settings:
            key = str((shot, basket))
            state = stats[key]
            for x1, y1, x2, y2, conf, cls in boxes:
                cls = int(cls)
                if cls == 4 and conf >= shot and state.register_shot(frame_idx):
                    events[key].append({'type': 'shot', 'seconds': round(frame_idx/fps, 3), 'confidence': float(conf)})
                elif cls == 1 and conf >= basket and state.register_basket(frame_idx):
                    events[key].append({'type': 'basket', 'seconds': round(frame_idx/fps, 3), 'confidence': float(conf)})
        frame_idx += 1
        if frame_idx % 150 == 0:
            print(f'Raw detections {frame_idx}/{total}', flush=True)
    cap.release()
    with (output / 'detections.csv').open('w', newline='', encoding='utf-8') as file:
        writer = csv.writer(file)
        writer.writerow(['frame', 'seconds', 'class', 'confidence', 'x1', 'y1', 'x2', 'y2'])
        writer.writerows(rows)
    report = {'frames': frame_idx, 'fps': fps, 'maxima': maxima, 'elapsed': time.perf_counter()-started,
        'raw_counts': {key: {'shots': state.shots_attempted, 'baskets': state.baskets_made, 'events': events[key]}
                       for key, state in stats.items()}}
    (output / 'report.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
    print(json.dumps(report), flush=True)

if __name__ == '__main__':
    main()
