"""Repeatable local checks; keeps generated audit artifacts in .audit/."""
from pathlib import Path
import argparse
import ast
import importlib.util
import json
import subprocess
import sys

ROOT = Path(__file__).resolve().parent
OUT = ROOT / '.audit'


def syntax_check():
    checked = 0
    failures = []
    for folder in ROOT.iterdir():
        if not folder.is_dir() or folder.name.startswith('.'):
            continue
        for path in folder.rglob('*.py'):
            if any(part.startswith('.') or part in {'node_modules', '__pycache__', 'OpenPose'} for part in path.relative_to(ROOT).parts):
                continue
            try:
                ast.parse(path.read_text(encoding='utf-8-sig'), filename=str(path))
                checked += 1
            except (SyntaxError, UnicodeError) as exc:
                failures.append({'file': str(path.relative_to(ROOT)), 'error': str(exc)})
    return {'checked': checked, 'failures': failures}


def video_check():
    import cv2
    import numpy as np
    from ultralytics import YOLO
    source = ROOT / 'basketball-shot-analysis-main/input/two_score_two_miss.mp4'
    cap = cv2.VideoCapture(str(source))
    assert cap.isOpened()
    total = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
    fps = cap.get(cv2.CAP_PROP_FPS)
    width, height = (int(cap.get(p)) for p in (cv2.CAP_PROP_FRAME_WIDTH, cv2.CAP_PROP_FRAME_HEIGHT))
    clip = OUT / 'real_clip.mp4'
    writer = cv2.VideoWriter(str(clip), cv2.VideoWriter_fourcc(*'mp4v'), fps, (width, height))
    assert writer.isOpened()
    frames = 0
    first = None
    while frames < globals().get('AUDIT_FRAME_LIMIT', 120):
        ok, frame = cap.read()
        if not ok:
            break
        if first is None:
            first = frame
        writer.write(frame)
        frames += 1
    writer.release()
    cap.release()
    folder = ROOT / 'Basketball-Shot-Detection-main'
    sys.path.insert(0, str(folder))
    from shot_detector import Shot_Detector
    from DetectedObject import DetectedObject
    from DetectedBall import DetectedBall

    # Vertical ball travel formerly divided by zero. Exercise real state logic.
    detector = Shot_Detector.__new__(Shot_Detector)
    detector.hoops = {0: DetectedObject(100, 100, 60, 20, 1, .9)}
    ball = DetectedBall(DetectedObject(100, 80, 10, 10, 1, .9))
    ball.add_detection(DetectedObject(100, 120, 10, 10, 2, .9))
    detector.balls = {0: ball}
    detector.down_ball = [[0, 0]]
    detector.makes = detector.attempts = 0
    detector.update_score()
    assert (detector.makes, detector.attempts) == (1, 1)
    history = Shot_Detector.__new__(Shot_Detector)
    history.balls, history.hoops, history.up_ball = {}, {}, []
    history.ballUid = 7
    history.frame_count = 100
    ball_id = history.add_ball(DetectedObject(100, 80, 10, 10, 100, .9))
    assert ball_id == 7
    for _ in range(40):
        history.balls[ball_id].add_detection(DetectedObject(100, 80, 10, 10, 100, .9))
    history.clean_detections()
    assert len(history.balls[ball_id].detections) == 30
    history.frame_count = 122
    history.clean_detections()
    assert not history.balls
    assert history.add_ball(DetectedObject(100, 80, 10, 10, 123, .9)) == 8
    for step in (1, 2):
        target = OUT / f'yolov8-step-{step}.mp4'
        makes, attempts = Shot_Detector(str(clip), str(target), step).run()
        result_cap = cv2.VideoCapture(str(target))
        output_frames = int(result_cap.get(cv2.CAP_PROP_FRAME_COUNT))
        assert result_cap.isOpened() and output_frames == frames, (output_frames, frames)
        result_cap.release()
        print(f'YOLOv8 step={step}: {makes}/{attempts}; output frames={output_frames}', flush=True)
    model = YOLO(str(ROOT / 'heat-check-master/heat-check-master/model/best.pt'))
    predictions = model(first, device='cpu', verbose=False)[0]
    heat_classes = model.names
    print('HeatCheck model classes:', heat_classes, 'boxes:', len(predictions.boxes), flush=True)
    prototype = subprocess.run(
        [sys.executable, str(ROOT / 'heat-check-master/heat-check-master/model/shot-detection.py'), str(clip)],
        capture_output=True, text=True, encoding='utf-8', errors='replace', timeout=180,
    )
    (OUT / 'heatcheck-prototype.log').write_text(prototype.stdout + prototype.stderr, encoding='utf-8')
    assert prototype.returncode == 0, prototype.stderr
    return {'source_frames': total, 'tested_frames': frames, 'fps': fps, 'vertical_trajectory': 'passed',
            'history_and_ball_ids': 'passed', 'yolov8_video_steps': [1, 2], 'heatcheck_classes': heat_classes,
            'heatcheck_first_frame_boxes': len(predictions.boxes), 'heatcheck_prototype': prototype.stdout[-1000:]}


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--video', action='store_true')
    parser.add_argument('--full-video', action='store_true', help='Check all 403 frames of the bundled real clip')
    args = parser.parse_args()
    OUT.mkdir(exist_ok=True)
    results = {'syntax': syntax_check()}
    if args.full_video:
        # The default check uses a short clip for quick verification.
        globals()['AUDIT_FRAME_LIMIT'] = 1000000
    if args.video or args.full_video:
        results['video'] = video_check()
    filename = 'verification-full.json' if args.full_video else ('verification.json' if args.video else 'syntax.json')
    (OUT / filename).write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(results, ensure_ascii=False, indent=2))
    assert not results['syntax']['failures']
