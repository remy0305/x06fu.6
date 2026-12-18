"""Run with `python 啟動籃球分析.py`. GUI uses stdlib only; AI uses existing venv."""
from pathlib import Path
import argparse
import json
import os
import queue
import shutil
import sys
import re
import subprocess
import threading
import time
import urllib.request
import webbrowser

PROJECT = Path(__file__).resolve().parent / 'x06fu.6'
PYTHON = PROJECT / 'BE/.venv311/Scripts/python.exe'
VITE = PROJECT / 'FE/node_modules/vite/bin/vite.js'
LOGS = PROJECT / 'launcher-logs'
NODE = shutil.which('node')
HTTP = urllib.request.build_opener(urllib.request.ProxyHandler({}))


def find_gui_python():
    """An editor may launch this file with an AI venv lacking Tcl/Tk."""
    candidates = [Path(sys.base_prefix) / 'python.exe']
    for folder in os.environ.get('PATH', '').split(os.pathsep):
        if folder:
            candidates.append(Path(folder.strip('"')) / 'python.exe')
    if os.name == 'nt':
        import winreg
        for hive in (winreg.HKEY_CURRENT_USER, winreg.HKEY_LOCAL_MACHINE):
            for view in (winreg.KEY_WOW64_64KEY, winreg.KEY_WOW64_32KEY):
                try:
                    with winreg.OpenKey(hive, r'SOFTWARE\Python\PythonCore', 0, winreg.KEY_READ | view) as key:
                        index = 0
                        while True:
                            try:
                                version = winreg.EnumKey(key, index)
                            except OSError:
                                break
                            index += 1
                            try:
                                with winreg.OpenKey(key, version + r'\InstallPath') as install:
                                    folder = winreg.QueryValueEx(install, '')[0]
                                    candidates.append(Path(folder) / 'python.exe')
                            except OSError:
                                continue
                except OSError:
                    continue
        py = shutil.which('py')
        if py:
            try:
                listing = subprocess.run([py, '-0p'], capture_output=True, text=True, timeout=10)
                for line in (listing.stdout + listing.stderr).splitlines():
                    match = re.search(r'([A-Za-z]:\\.+?python(?:w)?\.exe)\s*$', line, re.I)
                    if match:
                        candidates.append(Path(match.group(1)))
            except (OSError, subprocess.TimeoutExpired):
                pass
    env = os.environ.copy()
    for key in ('PYTHONHOME', 'PYTHONPATH', 'VIRTUAL_ENV', 'TCL_LIBRARY', 'TK_LIBRARY'):
        env.pop(key, None)
    seen = {os.path.normcase(str(Path(sys.executable).resolve()))}
    for candidate in candidates:
        identity = os.path.normcase(str(candidate.resolve()))
        if identity in seen or not candidate.is_file():
            continue
        seen.add(identity)
        try:
            result = subprocess.run([str(candidate), '-c',
                'import tkinter as t; r=t.Tk(); r.withdraw(); r.destroy()'],
                env=env, capture_output=True, timeout=15,
                creationflags=subprocess.CREATE_NO_WINDOW if os.name == 'nt' else 0)
            if result.returncode == 0:
                return candidate, env
        except (OSError, subprocess.TimeoutExpired):
            continue
    return None, env


def fallback_gui_runtime(already_relaunched=False):
    candidate, env = find_gui_python() if not already_relaunched else (None, None)
    if candidate:
        print('目前環境缺少視窗元件，已自動切換至：' + str(candidate), flush=True)
        return subprocess.call([str(candidate), str(Path(__file__).resolve()),
                                *sys.argv[1:], '--gui-runtime'], env=env)
    text = '找不到能開啟視窗的 Python。請修復一般 Python 安裝，啟用 Tcl/Tk 與 IDLE 元件後重新執行。AI 虛擬環境不需要更動。'
    if os.name == 'nt':
        import ctypes
        ctypes.windll.user32.MessageBoxW(None, text, '無法開啟啟動視窗', 16)
    print(text, file=sys.stderr)
    return 1


def fetch(url):
    try:
        with HTTP.open(url, timeout=1) as response:
            return response.read().decode('utf-8', errors='replace')
    except (OSError, ValueError):
        return None


def backend_ready():
    try:
        data = json.loads(fetch('http://127.0.0.1:8000/health') or '{}')
        return data.get('server') == 'running' and data.get('analysis_ready') and data.get('pose_model_present')
    except (ValueError, TypeError):
        return False


def frontend_ready():
    return '/@vite/client' in (fetch('http://localhost:5173') or '')


def required_files(video=True):
    paths = [PYTHON, PROJECT / 'train-4/weights/best.pt',
             PROJECT / 'mobile-android/app/src/main/assets/pose_landmarker_lite.task']
    paths += [VITE, PROJECT / 'BE/app.py'] if video else [PROJECT / 'webcam_debug.py']
    missing = [str(path) for path in paths if not path.is_file()]
    if video and not NODE:
        missing.append('Node.js (node.exe)')
    return missing


class Launcher:
    def __init__(self, root, tk, ttk, messagebox):
        self.root, self.tk, self.messagebox = root, tk, messagebox
        self.processes = {}
        self.lock = threading.Lock()
        self.cancel = threading.Event()
        self.events = queue.Queue()
        self.busy = False
        self.closed = False
        self.camera_started = None
        root.title('SwishAI 籃球分析')
        root.geometry('590x470')
        root.resizable(False, False)
        style = ttk.Style()
        if 'vista' in style.theme_names():
            style.theme_use('vista')
        style.configure('TButton', font=('Microsoft JhengHei UI', 12), padding=12)
        style.configure('TLabel', font=('Microsoft JhengHei UI', 11))
        panel = ttk.Frame(root, padding=24)
        panel.pack(fill='both', expand=True)
        ttk.Label(panel, text='籃球分析', font=('Microsoft JhengHei UI', 22, 'bold')).pack(anchor='w')
        ttk.Label(panel, text='選擇測試方式，程式會自動準備分析環境。').pack(anchor='w', pady=(8, 20))
        self.video_button = ttk.Button(panel, text='① 影片分析：開啟網頁並上傳影片', command=self.video)
        self.video_button.pack(fill='x')
        options = ttk.Frame(panel)
        options.pack(fill='x', pady=(20, 12))
        ttk.Label(options, text='攝影機：').pack(side='left')
        self.camera_choice = ttk.Combobox(options, state='readonly', width=20,
            values=['0（預設攝影機）', '1（第二台攝影機）', '2（第三台攝影機）'])
        self.camera_choice.current(0)
        self.camera_choice.pack(side='left', padx=8)
        self.debug = tk.BooleanVar(value=True)
        ttk.Checkbutton(options, text='顯示判斷 Debug', variable=self.debug).pack(side='right')
        ttk.Button(panel, text='② 攝影機：開始即時分析', command=self.camera).pack(fill='x')
        self.status = tk.StringVar(value='準備就緒。影片的 Debug 開關在網頁分析設定中。')
        ttk.Label(panel, textvariable=self.status, wraplength=530, foreground='#235078').pack(fill='x', pady=20)
        actions = ttk.Frame(panel)
        actions.pack(fill='x', side='bottom', pady=(0, 32))
        ttk.Button(actions, text='停止本次啟動的分析', command=self.stop).pack(side='left', fill='x', expand=True)
        ttk.Button(actions, text='查看啟動紀錄', command=self.logs).pack(side='left', fill='x', expand=True, padx=(10, 0))
        ttk.Label(panel, text='攝影機按 Q 結束。關閉此視窗會停止本次啟動的服務。',
                  font=('Microsoft JhengHei UI', 9)).pack(side='bottom', anchor='w')
        root.protocol('WM_DELETE_WINDOW', self.close)
        root.after(300, self.poll)

    def exists(self, name):
        with self.lock:
            process = self.processes.get(name)
            return process is not None and process.poll() is None

    def spawn(self, name, args, cwd):
        with self.lock:
            if self.cancel.is_set() or self.closed:
                raise RuntimeError('已取消啟動。')
            current = self.processes.get(name)
            if current and current.poll() is None:
                return current
            LOGS.mkdir(exist_ok=True)
            with (LOGS / f'{name}.stdout.log').open('w', encoding='utf-8') as stdout, \
                 (LOGS / f'{name}.stderr.log').open('w', encoding='utf-8') as stderr:
                env = os.environ.copy()
                env['PYTHONUNBUFFERED'] = '1'
                env['PYTHONIOENCODING'] = 'utf-8'
                if name == 'frontend':
                    env['VITE_API_URL'] = 'http://127.0.0.1:8000'
                process = subprocess.Popen([str(a) for a in args], cwd=str(cwd), env=env,
                    stdout=stdout, stderr=stderr,
                    creationflags=subprocess.CREATE_NO_WINDOW if os.name == 'nt' else 0)
            self.processes[name] = process
            return process

    def validate(self, video):
        missing = required_files(video)
        if missing:
            self.messagebox.showerror('缺少必要檔案', '找不到以下檔案或工具：\n\n' + '\n'.join(missing))
        return not missing

    def video(self):
        if self.busy or not self.validate(True):
            return
        self.cancel.clear()
        self.busy = True
        self.video_button.state(['disabled'])
        self.status.set('正在啟動影片分析，準備完成後會自動開啟瀏覽器…')
        threading.Thread(target=self.start_video, daemon=True).start()

    def start_video(self):
        try:
            if not backend_ready():
                self.spawn('backend', [PYTHON, '-m', 'uvicorn', 'app:app', '--host', '127.0.0.1', '--port', '8000'], PROJECT / 'BE')
            if not frontend_ready():
                self.spawn('frontend', [NODE, VITE, '--host', '127.0.0.1', '--port', '5173', '--strictPort'], PROJECT / 'FE')
            deadline = time.monotonic() + 120
            while not self.cancel.is_set() and time.monotonic() < deadline:
                if backend_ready() and frontend_ready():
                    if not self.cancel.is_set():
                        self.events.put(('ready', '影片分析已就緒！請在瀏覽器上傳影片並開始分析。'))
                    return
                with self.lock:
                    failed = [name for name in ('backend', 'frontend') if name in self.processes and self.processes[name].poll() is not None]
                if failed:
                    raise RuntimeError('、'.join(failed) + ' 啟動失敗。請查看啟動紀錄，確認連接埠或模型載入問題。')
                self.cancel.wait(1)
            if not self.cancel.is_set():
                raise RuntimeError('啟動逾時，請查看啟動紀錄。')
        except Exception as exc:
            if not self.cancel.is_set():
                self.events.put(('error', str(exc)))
        finally:
            self.events.put(('done', ''))

    def camera(self):
        if self.busy and self.cancel.is_set():
            self.status.set('正在停止啟動程序，請稍候再開啟攝影機。')
            return
        if not self.validate(False):
            return
        if self.exists('camera'):
            self.status.set('攝影機分析已開啟，請切換至攝影機畫面。')
            return
        self.cancel.clear()
        args = [PYTHON, PROJECT / 'webcam_debug.py', '--camera', self.camera_choice.current()]
        if not self.debug.get():
            args.append('--no-debug')
        try:
            self.spawn('camera', args, PROJECT)
            self.camera_started = time.monotonic()
            self.status.set('正在載入模型與攝影機… 畫面開啟後按 Q 結束。')
        except Exception as exc:
            self.status.set('攝影機啟動失敗：' + str(exc))

    def poll(self):
        while not self.events.empty():
            kind, text = self.events.get_nowait()
            if kind == 'done':
                self.busy = False
                self.video_button.state(['!disabled'])
            elif not self.cancel.is_set():
                self.status.set(text)
                if kind == 'ready':
                    if not webbrowser.open('http://localhost:5173'):
                        self.status.set('分析已就緒，請開啟 http://localhost:5173')
        with self.lock:
            process = self.processes.get('camera')
            code = process.poll() if process else None
            if process and code is not None:
                del self.processes['camera']
        if process and code is not None:
            self.status.set('攝影機分析已結束。' if code == 0 else '攝影機無法啟動。請換攝影機編號，或查看 camera.stderr.log。')
        if not self.closed:
            self.root.after(500, self.poll)

    def stop(self):
        self.cancel.set()
        with self.lock:
            for process in self.processes.values():
                if process.poll() is None:
                    try:
                        process.terminate()
                    except OSError:
                        pass
            self.processes.clear()
        self.status.set('已停止本次啟動的服務，可以重新選擇測試方式。')

    def logs(self):
        LOGS.mkdir(exist_ok=True)
        os.startfile(str(LOGS))

    def close(self):
        self.closed = True
        self.stop()
        self.root.destroy()


def main():
    parser = argparse.ArgumentParser(description='SwishAI 中文啟動視窗')
    parser.add_argument('--check', action='store_true', help='只檢查啟動所需檔案')
    parser.add_argument('--check-gui', action='store_true', help='檢查視窗環境與自動切換功能')
    parser.add_argument('--gui-runtime', action='store_true', help=argparse.SUPPRESS)
    args = parser.parse_args()
    if args.check:
        missing = sorted(set(required_files(True) + required_files(False)))
        if missing:
            raise SystemExit('Missing: ' + ', '.join(missing))
        print('OK: Python runtime, Node, Vite, YOLO, MediaPipe, Webcam.')
        return
    try:
        import tkinter as tk
        from tkinter import ttk, messagebox
    except ImportError:
        raise SystemExit(fallback_gui_runtime(args.gui_runtime))
    try:
        root = tk.Tk()
    except tk.TclError:
        raise SystemExit(fallback_gui_runtime(args.gui_runtime))
    if args.check_gui:
        root.withdraw()
        Launcher(root, tk, ttk, messagebox).close()
        print('OK: GUI created successfully.')
        return
    Launcher(root, tk, ttk, messagebox)
    root.mainloop()


if __name__ == '__main__':
    main()
