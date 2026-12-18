import csv
import json
from pathlib import Path
import sys
root = Path(__file__).resolve().parent
sys.path.insert(0, str(root / 'BE'))
import app
folder = Path(sys.argv[1])
metadata = json.loads((folder / 'report.json').read_text())
frames = {}
for r in csv.DictReader((folder / 'detections.csv').open()):
    frames.setdefault(int(r['frame']), []).append({'class': int(r['class']), 'confidence': float(r['confidence']),
        'box': tuple(float(r[k]) for k in ['x1','y1','x2','y2'])})
processor = app.VideoProcessor('trace', None, None, False, app.ProcessingMode.STATS_ONLY)
stats = app.GameStats(metadata['fps'])
trace = []
for index in range(metadata['frames']):
    processor._process_observations(frames.get(index, []), stats, index)
    d = stats.trajectory
    item = {'t': index/stats.fps, 'shot': stats.shots_attempted, 'basket': stats.baskets_made,
        'hoop': d.hoop, 'hoop_age': index/stats.fps-d.hoop_seen, 'approach': d.approach,
        'crossed': d.crossed, 'path': list(d.path),
        'balls': [v for v in frames.get(index, []) if v['class'] == 0]}
    trace.append(item)
    if index % 3 == 0 and 1.1 <= item['t'] <= 1.95:
        print(json.dumps(item))
(folder / 'trajectory-trace.json').write_text(json.dumps(trace), encoding='utf-8')
