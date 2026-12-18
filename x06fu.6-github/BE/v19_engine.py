"""x06fu.6 1.9.0 判定（與 Android App 1.9.0 相同的 Java 程式）用在 iPhone 上傳的影片。

iPhone（Expo Go）上傳影片 → 這台電腦分析。原本的出手／進球數來自 scoring.py（舊判定）；
現在改用 mobile-android 的 1.9.0 判斷程式（兩段式偵測、紅框過濾、嚴格出手），
透過 tools/replay/ReplayStrict 逐格回放，結果覆蓋回傳給手機的「投／進」。
參數：mobile-android/app/src/main/assets/detection.properties，
     另可放 BE/detection-override.properties（只寫要改的行）。
"""
import json, os, subprocess, sys, tempfile, threading
from pathlib import Path

BE = Path(__file__).resolve().parent
ANDROID = BE.parent / 'mobile-android'
SRC = ANDROID / 'app/src/main/java/com/swishai/mobile'
REPLAY = ANDROID / 'tools/replay'
ASSETS = ANDROID / 'app/src/main/assets'
CLASSES = BE / '.v19-classes'
NAMES = ['AnalysisEngine', 'ShotDebug', 'ShotJudge', 'HoopFocus', 'BallArc', 'DescendingShot', 'HandRelease',
         'YoloDecoder', 'DetectionConfig', 'BallFilter', 'ShotGate', 'TwoStage']
_lock = threading.Lock()

def _exe(name):
    p = ANDROID / '.tools/jdk/bin' / (name + ('.exe' if os.name == 'nt' else ''))
    return str(p) if p.exists() else name

def _sources():
    return [SRC / (n + '.java') for n in NAMES] + [REPLAY / 'ReplayStrict.java']

def ensure_compiled():
    with _lock:
        marker = CLASSES / 'com/swishai/mobile/ReplayStrict.class'
        newest = max(p.stat().st_mtime for p in _sources())
        if marker.exists() and marker.stat().st_mtime >= newest:
            return
        CLASSES.mkdir(exist_ok=True)
        r = subprocess.run([_exe('javac'), '-encoding', 'UTF-8', '-d', str(CLASSES)] + [str(p) for p in _sources()],
                           capture_output=True, text=True, encoding='utf-8', errors='replace')
        if r.returncode:
            raise RuntimeError('1.9.0 判定程式編譯失敗：' + r.stderr[-800:])

def analyse(video, max_seconds=None, fps=8):
    """回傳 {'shots':投, 'baskets':進, 'events':[...]}；失敗丟出例外。"""
    ensure_compiled()
    config = str(ASSETS / 'detection.properties')
    override = BE / 'detection-override.properties'
    if override.is_file():
        config += os.pathsep + str(override)
    fd, out = tempfile.mkstemp(suffix='.json', prefix='v19-'); os.close(fd)
    try:
        cmd = [_exe('java'), '-Dfile.encoding=UTF-8', '-cp', str(CLASSES), 'com.swishai.mobile.ReplayStrict',
               sys.executable, str(REPLAY / 'replay_server.py'), str(ASSETS / 'basketball.onnx'), str(video),
               str(fps), config, out] + ([str(max_seconds)] if max_seconds else [])
        r = subprocess.run(cmd, capture_output=True, text=True, encoding='utf-8', errors='replace', timeout=1800)
        if r.returncode or not os.path.getsize(out):
            raise RuntimeError('1.9.0 判定失敗：' + (r.stderr or r.stdout)[-800:])
        data = json.load(open(out, encoding='utf-8'))
        return {'shots': data['judge_shots'], 'baskets': data['judge_made'], 'events': data['events'], 'log': data.get('log', '')}
    finally:
        try: os.remove(out)
        except OSError: pass
