"""Start real local services, check HTTP/API responses, then stop our processes."""
from pathlib import Path
import json
import os
import subprocess
import time
import sys
import urllib.error
import urllib.request

ROOT = Path(__file__).resolve().parent
OUT = ROOT / '.audit'
OUT.mkdir(exist_ok=True)
results = {}
running = []


def request(url, data=None, headers=None, method=None):
    req = urllib.request.Request(url, data=data, headers=headers or {}, method=method)
    try:
        response = urllib.request.urlopen(req, timeout=5)
    except urllib.error.HTTPError as exc:
        response = exc
    with response:
        return response.status, response.read(), dict(response.headers)


def start(name, command, cwd, url, environment=None):
    log = (OUT / f'{name}-server.log').open('w', encoding='utf-8')
    env = os.environ.copy()
    env.update(environment or {})
    env['PYTHONIOENCODING'] = 'utf-8'
    proc = subprocess.Popen(command, cwd=cwd, env=env, stdout=log, stderr=subprocess.STDOUT)
    running.append((proc, log))
    deadline = time.monotonic() + 50
    while time.monotonic() < deadline:
        if proc.poll() is not None:
            raise RuntimeError(f'{name} exited; read {log.name}')
        try:
            code, body, headers = request(url)
            assert code == 200, (code, body)
            results[name] = {'http_status': code}
            return body
        except (OSError, urllib.error.URLError):
            time.sleep(.5)
    raise RuntimeError(f'{name} did not become ready')


try:
    tracker = ROOT / 'shot-tracker-main'
    tracker_environment = '.venv-models' if '--tracker-models' in sys.argv else '.venv'
    start('shot-tracker', [str(tracker / tracker_environment / 'Scripts/python.exe'), '-m', 'uvicorn', 'app.server:app',
                         '--host', '127.0.0.1', '--port', '7879'], tracker, 'http://127.0.0.1:7879/')
    swish = ROOT / 'x06fu.6/BE'
    start('swishai-api', [str(swish / '.venv311/Scripts/python.exe'), '-m', 'uvicorn', 'app:app',
                         '--host', '127.0.0.1', '--port', '8800'], swish, 'http://127.0.0.1:8800/')
    code, body, _ = request('http://127.0.0.1:8800/health')
    health = json.loads(body)
    results['swishai-api']['health'] = health
    boundary = 'basketball-audit-boundary'
    video = (OUT / 'real_clip.mp4').read_bytes()
    payload = (f'--{boundary}\r\nContent-Disposition: form-data; name="file"; filename="audit.mp4"\r\n'
               'Content-Type: video/mp4\r\n\r\n').encode() + video + f'\r\n--{boundary}--\r\n'.encode()
    code, body, headers = request('http://127.0.0.1:8800/upload', payload,
        {'Content-Type': f'multipart/form-data; boundary={boundary}', 'Origin': 'http://127.0.0.1:5174'})
    assert code == 200, body
    file_id = json.loads(body)['file_id']
    if health['analysis_ready']:
        code, body, _ = request(f'http://127.0.0.1:8800/process/{file_id}?visualization=invalid', b'', method='POST')
        assert code == 400, (code, body)
    else:
        code, body, _ = request(f'http://127.0.0.1:8800/process/{file_id}', b'', method='POST')
        assert code == 503, (code, body)
        assert 'weights are missing' in json.loads(body)['detail']
    results['swishai-api'].update({'upload': 200, 'model_ready': health['analysis_ready'], 'process_guard_response': code,
                                  'cors_origin': headers.get('access-control-allow-origin')})
    fe = ROOT / 'x06fu.6/FE'
    start('swishai-frontend', ['node', str(fe / 'node_modules/vite/bin/vite.js'), '--host', '127.0.0.1',
                             '--port', '5174', '--strictPort'], fe, 'http://127.0.0.1:5174/',
          {'VITE_API_URL': 'http://127.0.0.1:8800'})
    code, body, _ = request('http://127.0.0.1:5174/src/App.jsx')
    assert code == 200 and b'VITE_API_URL' in body
    results['swishai-frontend']['react_module_status'] = code
    heat = ROOT / 'heat-check-master/heat-check-master'
    start('heatcheck-server', ['node', str(heat / 'node_modules/next/dist/bin/next'), 'start', '--port', '3001'],
          heat / 'server', 'http://127.0.0.1:3001/')
    code, body, _ = request('http://127.0.0.1:3001/api/sessions', b'{}',
                            {'Content-Type': 'application/json'}, method='POST')
    assert code == 401, (code, body)
    results['heatcheck-server']['unauthenticated_sessions'] = code
    results['heatcheck-server']['database_and_oauth'] = 'not configured; not verified'
    if '--ai' in sys.argv:
        ai = ROOT / 'AI-basketball-analysis-master/AI-basketball-analysis-master'
        start('ai-basketball-flask', [str(ai / '.venv/Scripts/python.exe'), '-c',
              "from app import app; app.run(host='127.0.0.1', port=5001, debug=False, use_reloader=False)"],
              ai, 'http://127.0.0.1:5001/')
        picture = (ai / 'static/uploads/sample_image.jpg').read_bytes()
        payload = (f'--{boundary}\r\nContent-Disposition: form-data; name="image"; filename="audit-http.jpg"\r\n'
                   'Content-Type: image/jpeg\r\n\r\n').encode() + picture + f'\r\n--{boundary}--\r\n'.encode()
        code, body, _ = request('http://127.0.0.1:5001/detection_json', payload,
            {'Content-Type': f'multipart/form-data; boundary={boundary}'})
        assert code == 200, body
        classes = {item['class'] for item in json.loads(body)}
        assert {'Basketball', 'Hoop'} <= classes
        results['ai-basketball-flask'].update({'image_api_status': code, 'detected_classes': sorted(classes)})
    (OUT / 'services.json').write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding='utf-8')
    print(json.dumps(results, ensure_ascii=False, indent=2))
finally:
    for proc, log in reversed(running):
        if proc.poll() is None:
            proc.terminate()
            try:
                proc.wait(timeout=10)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait(timeout=5)
        log.close()
