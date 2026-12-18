"""1.9 回放比較（Windows）：同一支影片分別用「1.8 舊版」與「1.9 新版」判定跑一次，輸出對照表。

用法（在 tools\\replay 資料夾，或雙擊 執行-1.9比較.cmd）：
    .venv\\Scripts\\python.exe run_strict.py <影片或資料夾> [fps=8] [額外設定檔.properties]
結果：tools\\replay\\results-1.9\\<影片>-legacy.json、<影片>-v19.json，最後印出 score_strict.py 的表。
額外設定檔：只寫要改的參數（例如 ballMaskRects=... 或 minAboveFrames=3），會疊在 assets 預設值上，
           等同手機上的 Android/data/com.swishai.mobile/files/detection.properties。
"""
import os, sys, subprocess, ctypes, time, glob
here = os.path.dirname(os.path.abspath(__file__))
android = os.path.abspath(os.path.join(here, '..', '..'))
jdk = os.path.join(android, '.tools', 'jdk', 'bin')
src = os.path.join(android, 'app', 'src', 'main', 'java', 'com', 'swishai', 'mobile')
assets = os.path.join(android, 'app', 'src', 'main', 'assets')
classes = os.path.join(here, 'build-1.9')
out = os.path.join(here, 'results-1.9'); os.makedirs(out, exist_ok=True)

def short(p):
    if os.name != 'nt': return p
    buf = ctypes.create_unicode_buffer(1024)
    n = ctypes.windll.kernel32.GetShortPathNameW(p, buf, 1024)
    return buf.value if n else p

def exe(name):
    path = os.path.join(jdk, name + ('.exe' if os.name == 'nt' else ''))
    return path if os.path.exists(path) else name

target = sys.argv[1] if len(sys.argv) > 1 else os.path.join(android, '..', '..', '進球')
fps = sys.argv[2] if len(sys.argv) > 2 else '8'
extra = os.path.abspath(sys.argv[3]) if len(sys.argv) > 3 else None
names = ['AnalysisEngine', 'ShotDebug', 'ShotJudge', 'HoopFocus', 'BallArc', 'DescendingShot', 'HandRelease',
         'YoloDecoder', 'DetectionConfig', 'BallFilter', 'ShotGate', 'TwoStage']
files = [os.path.join(src, n + '.java') for n in names] + [os.path.join(here, 'ReplayStrict.java')]
r = subprocess.run([exe('javac'), '-encoding', 'UTF-8', '-d', classes] + files, capture_output=True, text=True, encoding='utf-8', errors='replace')
if r.returncode: sys.exit('編譯失敗：\n' + r.stderr)
videos = sorted(glob.glob(os.path.join(target, '*.mp4'))) if os.path.isdir(target) else [target]
config = short(os.path.join(assets, 'detection.properties')) + (os.pathsep + short(extra) if extra else '')
for v in videos:
    base = os.path.splitext(os.path.basename(v))[0]
    for tag, cfg in (('legacy', 'legacy'), ('v19', config)):
        target_json = os.path.join(out, f'{base}-{tag}.json')
        if os.path.exists(target_json) and not extra: continue
        t0 = time.time()
        tmp = os.path.join(out, f'run-{tag}.tmp')
        cmd = [exe('java'), '-Dfile.encoding=UTF-8', '-cp', classes, 'com.swishai.mobile.ReplayStrict', sys.executable,
               os.path.join(here, 'replay_server.py'), short(os.path.join(assets, 'basketball.onnx')), short(v), fps, cfg, tmp]
        r = subprocess.run(cmd, capture_output=True, text=True, encoding='utf-8', errors='replace')
        print(f'{base} [{tag}] {time.time() - t0:.0f}s ' + (r.stdout.strip() or r.stderr[-800:]), flush=True)
        if r.returncode == 0 and os.path.exists(tmp): os.replace(tmp, target_json)
subprocess.call([sys.executable, os.path.join(here, 'score_strict.py'), out, 'legacy', 'v19'])
