"""Play reference videos on screen and measure the phone's real camera output."""
import argparse
import hashlib
import json
import pathlib
import subprocess
import time
import cv2

p = argparse.ArgumentParser()
p.add_argument('folder')
p.add_argument('--indices', default='')
args = p.parse_args()
root = pathlib.Path(__file__).resolve().parent.parent
adb = str(root / '.tools/sdk/platform-tools/adb.exe')
out = root / 'verification-a54/optical-reference-suite'
out.mkdir(parents=True, exist_ok=True)
run_id = time.strftime('%Y%m%d-%H%M%S')
run_dir = out / run_id
run_dir.mkdir()
apk = root / 'app/build/outputs/apk/debug/app-debug.apk'
apk_sha256 = hashlib.sha256(apk.read_bytes()).hexdigest() if apk.exists() else None
selected = set(map(int, args.indices.split(','))) if args.indices else None
def run(*cmd, check=True):
    return subprocess.run([adb, *cmd], capture_output=True, text=True, encoding='utf-8', errors='replace', check=check)

cv2.namedWindow('x06fu.6 reference', cv2.WINDOW_NORMAL)
cv2.setWindowProperty('x06fu.6 reference', cv2.WND_PROP_FULLSCREEN, cv2.WINDOW_FULLSCREEN)
cv2.setWindowProperty('x06fu.6 reference', cv2.WND_PROP_TOPMOST, 1)
try:
    for index, path in enumerate(sorted(p for p in pathlib.Path(args.folder).glob('*.mp4') if not p.name.endswith('.partial.mp4'))):
        if selected is not None and index not in selected:
            continue
        cap = cv2.VideoCapture(str(path))
        fps = cap.get(cv2.CAP_PROP_FPS)
        count = int(cap.get(cv2.CAP_PROP_FRAME_COUNT))
        ok, frame = cap.read()
        if not ok or fps <= 0:
            raise RuntimeError(f'Cannot decode {path}')
        cv2.imshow('x06fu.6 reference', frame)
        cv2.waitKey(1000)
        run('shell', 'run-as', 'com.swishai.mobile', 'rm', '-f', 'files/optical-reference-ready.json', 'files/optical-reference-ack.json', 'files/optical-reference-result.json')
        proc = subprocess.Popen([adb, 'shell', 'am', 'instrument', '-w', '-e', 'duration_ms', str(round(count / fps * 1000)), '-e', 'class', 'com.swishai.mobile.OpticalReferenceTest', 'com.swishai.mobile.test/androidx.test.runner.AndroidJUnitRunner'], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding='utf-8', errors='replace')
        deadline = time.monotonic() + 90
        while time.monotonic() < deadline and proc.poll() is None:
            if run('shell', 'run-as', 'com.swishai.mobile', 'cat', 'files/optical-reference-ready.json', check=False).returncode == 0:
                break
            cv2.waitKey(100)
        else:
            raise RuntimeError(f'Phone did not become ready: {proc.communicate(timeout=5)[0]}')
        ack = out / 'ack.json'
        ack.write_text('{}', encoding='utf-8')
        run('push', str(ack), '/data/local/tmp/x06fu-optical-ack.json')
        run('shell', 'run-as', 'com.swishai.mobile', 'cp', '/data/local/tmp/x06fu-optical-ack.json', 'files/optical-reference-ack.json')
        start = time.monotonic()
        current = 0
        skipped = 0
        decoded = 1
        read_failure = False
        while time.monotonic() - start < count / fps:
            wanted = min(count - 1, int((time.monotonic() - start) * fps))
            if wanted > current:
                while current + 1 < wanted:
                    if not cap.grab():
                        break
                    skipped += 1
                    current += 1
                ok, frame = cap.read()
                if ok:
                    current += 1
                    decoded += 1
                    cv2.imshow('x06fu.6 reference', frame)
                else:
                    read_failure = True
                    break
            cv2.waitKey(1)
        cap.release()
        output = proc.communicate(timeout=30)[0]
        (run_dir / f'{index:02}-instrumentation.txt').write_text(output, encoding='utf-8')
        result = run('shell', 'run-as', 'com.swishai.mobile', 'cat', 'files/optical-reference-result.json', check=False)
        preview = subprocess.run([adb, 'exec-out', 'run-as', 'com.swishai.mobile', 'cat', 'files/optical-reference-preview.jpg'], capture_output=True)
        if preview.returncode == 0:
            (run_dir / f'{index:02}-preview.jpg').write_bytes(preview.stdout)
        trace = run('exec-out', 'run-as', 'com.swishai.mobile', 'cat', 'files/shot-trace.jsonl', check=False)
        if trace.returncode == 0:
            rows = []
            for line in trace.stdout.splitlines():
                try:
                    rows.append(json.loads(line))
                except json.JSONDecodeError:
                    continue
            if rows:
                session = rows[-1]['session']
                (run_dir / f'{index:02}-trace.jsonl').write_text(''.join(json.dumps(item, ensure_ascii=False)+'\n' for item in rows if item.get('session') == session), encoding='utf-8')
        row = {'run_id': run_id, 'index': index, 'file': path.name, 'duration': count/fps, 'apk_sha256': apk_sha256, 'source_frames': count, 'displayed_frames': decoded, 'last_frame': current, 'read_failure': read_failure, 'skipped_screen_frames': skipped, 'instrumentation_ok': proc.returncode == 0 and 'OK (1 test)' in output, 'phone_result': json.loads(result.stdout) if result.returncode == 0 else None}
        with (out / 'results.jsonl').open('a', encoding='utf-8') as f:
            f.write(json.dumps(row, ensure_ascii=False) + '\n')
        print(json.dumps(row, ensure_ascii=False), flush=True)
        if not row['instrumentation_ok'] or row['phone_result'] is None:
            break
finally:
    cv2.destroyAllWindows()
