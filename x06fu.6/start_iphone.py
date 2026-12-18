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


def lan_ip():
    """電腦連網用的那張網卡的 IP（例如手機熱點），避免 Expo 選到 VMware / Docker 的虛擬網卡。"""
    import socket
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(('8.8.8.8', 80))  # 不會真的送出資料，只是讓系統選出對外的網卡
        return s.getsockname()[0]
    except OSError:
        return None
    finally:
        s.close()


def health():
    try:
        with urlopen('http://127.0.0.1:8000/health', timeout=2) as response:
            return json.load(response)
    except (URLError, OSError, ValueError):
        return None


def main():
    env = {**os.environ, 'PYTHONUTF8': '1', 'PYTHONIOENCODING': 'utf-8'}
    token_file = ROOT / 'expo-token.txt'
    if token_file.is_file():
        token = token_file.read_text(encoding='utf-8-sig').strip()
        if token:
            env['EXPO_TOKEN'] = token  # 用 Expo 存取權杖登入 Expo CLI（不用 npx expo login）
            print('Expo CLI: using access token from expo-token.txt', flush=True)
    ip = lan_ip()
    if ip:
        env['REACT_NATIVE_PACKAGER_HOSTNAME'] = ip
        print(f'iPhone will connect to this computer at {ip}', flush=True)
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
        return subprocess.call(['node', 'node_modules/expo/bin/cli', 'start', '--go', '--lan'],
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
