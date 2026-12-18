"""Replay saved raw detections without rerunning the neural network."""
import csv
import json
from pathlib import Path
import sys

root = Path(__file__).resolve().parent
sys.path.insert(0, str(root / 'BE'))
import app

folder = Path(sys.argv[1]) if len(sys.argv) > 1 else root / 'diagnostics/890289c7-bf2f-43b6-9885-4643b38adb0a'
metadata = json.loads((folder / 'report.json').read_text())
rows = list(csv.DictReader((folder / 'detections.csv').open()))
grouped = {}
for row in rows:
    grouped.setdefault(int(row['frame']), []).append({'class': int(row['class']),
        'confidence': float(row['confidence']), 'box': tuple(float(row[k]) for k in ['x1','y1','x2','y2'])})
processor = app.VideoProcessor('replay', None, None, False, app.ProcessingMode.STATS_ONLY)
stats = app.GameStats(metadata['fps'])
events = []
previous = (0, 0)
for frame in range(metadata['frames']):
    processor._process_observations(grouped.get(frame, []), stats, frame)
    current = (stats.shots_attempted, stats.baskets_made)
    if current != previous:
        events.append({'seconds': round(frame/stats.fps, 3), 'shots': current[0], 'baskets': current[1]})
        previous = current
report = {'stats': {'shots': stats.shots_attempted, 'baskets': stats.baskets_made, 'accuracy': stats.accuracy}, 'events': events}
(folder / 'scoring-after.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
print(json.dumps(report), flush=True)
