"""Compare completed desktop replays with filename labels, without treating labels as verified."""
import json
import pathlib
import re
import subprocess
import sys

root = pathlib.Path(__file__).resolve().parent.parent
videos = sorted((root.parent.parent / '進球').glob('*.mp4'))
logs = root / 'verification-a54/reference-videos'
results = []
for index, video in enumerate(videos):
    log = logs / f'video-{index:02}-size416-fps12.jsonl'
    if not log.exists():
        continue
    # A log still being written is not evidence of a completed video.
    with log.open(encoding='utf-8') as rows:
        first = rows.readline()
        if not first or pathlib.Path(json.loads(first).get('source_path', '')).resolve() != video.resolve():
            continue
        row_count = 1 + sum(1 for _ in rows)
    import cv2
    cap = cv2.VideoCapture(str(video))
    fps = cap.get(cv2.CAP_PROP_FPS)
    frames = cap.get(cv2.CAP_PROP_FRAME_COUNT)
    cap.release()
    if fps <= 0 or row_count < max(1, int(frames / fps * 12) - 2):
        continue
    segments = re.findall(r'出手(\d+)[_-]+([0-9]+(?:-[0-9]+)*)', video.stem)
    expected_shots = sum(int(n) for n, _ in segments)
    expected_made = sum(len([v for v in made.split('-') if v]) for _, made in segments)
    run = subprocess.run([sys.executable, str(root / 'tools/replay-shot-log.py'), str(log)], capture_output=True, text=True, encoding='utf-8', errors='replace', check=True)
    match = re.search(r'TOTAL shots=(\d+) made=(\d+)', run.stdout)
    if not match:
        raise RuntimeError(f'No replay total: {video.name}')
    shots, made = map(int, match.groups())
    results.append({'file':video.name, 'expected_shots_from_filename':expected_shots, 'expected_made_from_filename':expected_made,
                    'desktop_shots':shots, 'desktop_made':made, 'shot_difference':shots-expected_shots,
                    'made_difference':made-expected_made, 'sampled_frames':row_count})
target = root / 'verification-a54/reference-videos/summary-current.json'
target.write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf-8')
print(json.dumps(results, ensure_ascii=False, indent=2))
