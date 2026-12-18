from pathlib import Path
import json
import shutil
import cv2
import httpx

root = Path(__file__).resolve().parent
destination = root / 'diagnostics/recent'
destination.mkdir(parents=True, exist_ok=True)
report = []
with httpx.Client(timeout=10) as client:
    for source in sorted((root / 'BE/uploads').glob('*.mp4'), key=lambda p: p.stat().st_mtime, reverse=True)[:3]:
        cap = cv2.VideoCapture(str(source))
        item = {'file': source.name, 'frames': int(cap.get(cv2.CAP_PROP_FRAME_COUNT)),
                'fps': cap.get(cv2.CAP_PROP_FPS),
                'status': client.get(f'http://127.0.0.1:8000/status/{source.stem}').json()}
        cap.release()
        target = destination / source.name
        if not target.exists():
            shutil.copy2(source, target)
        report.append(item)
print(json.dumps(report), flush=True)
(destination / 'inventory.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
