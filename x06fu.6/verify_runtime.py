"""Exercise the real checkpoint and API against a basketball clip."""
import json
import argparse
import sys
import time
from pathlib import Path

import cv2
from fastapi.testclient import TestClient

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT / 'BE'))
import app as backend

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('source', type=Path)
    parser.add_argument('--full', action='store_true')
    parser.add_argument('--mode', choices=['all'] + [mode.value for mode in backend.ProcessingMode], default='all')
    parser.add_argument('--report')
    args = parser.parse_args()
    source = args.source.resolve()
    report = {'source': str(source), 'modes': {}}
    with TestClient(backend.app) as client:
        report['health'] = client.get('/health').json()
        assert report['health']['analysis_ready'], report['health']
        model = backend.get_model()
        report['model'] = {'names': model.names, 'parameters': sum(p.numel() for p in model.model.parameters()),
                           'bytes': backend.Config.MODEL_PATH.stat().st_size, 'yaml': model.model.yaml.get('yaml_file')}
        for mode in backend.ProcessingMode:
            if args.mode != 'all' and args.mode != mode.value:
                continue
            with source.open('rb') as video:
                upload = client.post('/upload', files={'file': (source.name, video, 'video/mp4')})
            assert upload.status_code == 200, upload.text
            fid = upload.json()['file_id']
            start = time.perf_counter()
            response = client.post(f'/process/{fid}', params={'test_mode': 'false' if args.full else 'true', 'mode': mode.value})
            assert response.status_code == 200, response.text
            deadline = time.monotonic() + 600
            while time.monotonic() < deadline:
                status = client.get(f'/status/{fid}').json()
                if status['status'] in ('completed', 'error', 'stopped'):
                    break
                time.sleep(0.5)
            assert status['status'] == 'completed', status
            elapsed = time.perf_counter() - start
            download = client.get(f'/download/{fid}')
            assert download.status_code == 200 and len(download.content) > 1000
            output = backend.Config.PROCESSED_DIR / f'{fid}_processed.mp4'
            cap = cv2.VideoCapture(str(output))
            frames, fps = int(cap.get(cv2.CAP_PROP_FRAME_COUNT)), cap.get(cv2.CAP_PROP_FPS)
            success, frame = cap.read()
            assert success and frames > status['progress'] and fps > 0
            cv2.imwrite(str(ROOT / f'verified-{mode.value}.jpg'), frame)
            cap.release()
            report['modes'][mode.value] = {**status, 'elapsed_seconds': round(elapsed, 2),
                'analysis_fps': round(status['progress'] / elapsed, 2), 'output': str(output),
                'output_frames': frames, 'output_fps': fps}
            print(json.dumps(report['modes'][mode.value]), flush=True)
        report['invalid_video_rejected'] = client.post('/upload', files={'file': ('x.txt', b'x', 'text/plain')}).status_code == 400
    filename = args.report or ('verification-improved.json' if args.full else 'verification.json')
    (ROOT / filename).write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding='utf-8')

if __name__ == '__main__':
    main()
