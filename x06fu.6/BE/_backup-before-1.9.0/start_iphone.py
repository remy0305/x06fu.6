"""Run the local inference service and Expo Go in one Windows terminal."""
import json
import os
from pathlib import Path
import subprocess
import sys
import time
from urllib.error import URLError
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parent


def health():
    try:
        with urlopen('http://127.0.0.1:8000/health', timeout=2) as response:
            return json.load(response)
    except (URLError, OSError, ValueError):
        return None


def main():
    env = {**os.environ, 'PYTHONUTF8': '1', 'PYTHONIOENCODING': 'utf-8'}
    proc = None
    try:
        info = health()
        if info is None:
            proc = subprocess.Popen([sys.executable, '-m', 'uvicorn', 'app:app', '--host',
                                     '0.0.0.0', '--port', '8000'], cwd=ROOT / 'BE', env=env)
            print('Loading the basketball AI model...', flush=True)
            for _ in range(120):
                if proc.poll() is not None:
                    raise RuntimeError('The analysis server could not start. Check port 8000 and the error above.')
                info = health()
                if info is not None:
                    break
                time.sleep(1)
        if not info or not info.get('analysis_ready') or not info.get('pose_model_present'):
            raise RuntimeError('Check train-4/weights/best.pt and the pose model in mobile-android/app/src/main/assets.')
        print('Connect the iPhone to the same Wi-Fi and scan the Expo QR code. Ctrl+C to stop.', flush=True)
        return subprocess.call(['node', 'node_modules/expo/bin/cli', 'start', '--go', '--offline'],
                               cwd=ROOT / 'mobile-expo', env=env)
    finally:
        if proc is not None and proc.poll() is None:
            proc.terminate()
            proc.wait()


if __name__ == '__main__':
    try:
        sys.exit(main())
    except KeyboardInterrupt:
        pass
    except Exception as error:
        sys.exit(str(error))
