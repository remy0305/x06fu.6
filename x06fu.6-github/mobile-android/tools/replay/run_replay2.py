"""Run Replay over every video in 進球/ (Windows). Writes one JSON per video + summary."""
import os, sys, subprocess, json, ctypes, time
here = os.path.dirname(os.path.abspath(__file__))
root = os.path.abspath(os.path.join(here, '..', '..', '..', '..'))       # x06fu.6
android = os.path.abspath(os.path.join(here, '..', '..'))               # mobile-android
java = os.path.join(android, '.tools', 'jdk', 'bin', 'java.exe')
model = os.path.join(android, 'app', 'src', 'main', 'assets', 'basketball.onnx')
fps = sys.argv[1] if len(sys.argv) > 1 else '8'
tag = sys.argv[2] if len(sys.argv) > 2 else 'baseline-1.5.1'
only = sys.argv[3] if len(sys.argv) > 3 else ''
only = '' if only in ('ALL', '""') else only
jar = sys.argv[4] if len(sys.argv) > 4 else 'replay.jar'
long_side = sys.argv[5] if len(sys.argv) > 5 else '640'
skip = '視角4_位子3'
offset = sys.argv[6] if len(sys.argv) > 6 else '0'
out = os.path.join(here, 'results', f'{tag}-fps{fps}-off{offset}'); os.makedirs(out, exist_ok=True)
def short(p):
    buf = ctypes.create_unicode_buffer(1024)
    n = ctypes.windll.kernel32.GetShortPathNameW(p, buf, 1024)
    return buf.value if n else p
videos = sorted(f for f in os.listdir(os.path.join(root, '進球')) if f.lower().endswith('.mp4') and only in f and skip not in f)
for v in videos:
    target = os.path.join(out, v + '.json')
    if os.path.exists(target): continue
    src = short(os.path.join(root, '進球', v))
    t0 = time.time()
    cmd = [java, '-cp', os.path.join(here, jar), 'com.swishai.mobile.Replay2', sys.executable,
           os.path.join(here, 'detect_server2.py'), src, fps, long_side, target + '.tmp', model, offset]
    r = subprocess.run(cmd, capture_output=True, text=True, encoding='utf-8', errors='replace')
    log = open(os.path.join(out, 'log.txt'), 'a', encoding='utf-8')
    log.write(f'{v}\t{time.time()-t0:.0f}s\texit={r.returncode}\n{r.stdout}{r.stderr[-2000:]}\n'); log.close()
    if r.returncode == 0 and os.path.exists(target + '.tmp'):
        data = json.load(open(target + '.tmp', encoding='utf-8')); data['video'] = v
        json.dump(data, open(target, 'w', encoding='utf-8'), ensure_ascii=False); os.remove(target + '.tmp')
open(os.path.join(out, 'DONE'), 'w').write(time.strftime('%Y-%m-%d %H:%M:%S'))
