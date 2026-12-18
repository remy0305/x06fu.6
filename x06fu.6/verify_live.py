"""Verify the running frontend proxy and stop/custom-threshold API."""
import json
from pathlib import Path
import time
import httpx

root = Path(__file__).resolve().parent
with httpx.Client(base_url='http://127.0.0.1:5173', timeout=60) as client:
    page = client.get('/')
    assert page.status_code == 200 and '<div id="root">' in page.text
    health = client.get('/health').json()
    assert health['analysis_ready'], health
    with (root.parent / '.audit/real_clip.mp4').open('rb') as source:
        response = client.post('/upload', files={'file': ('real_clip.mp4', source, 'video/mp4')})
    response.raise_for_status()
    fid = response.json()['file_id']
    response = client.post(f'/process/{fid}', params={'mode': 'stats_only', 'test_mode': 'true',
        'thresholds': json.dumps({'4': 0.8})})
    response.raise_for_status()
    start_http = response.status_code
    for _ in range(100):
        status = client.get(f'/status/{fid}').json()
        if status['status'] == 'processing':
            break
        time.sleep(0.1)
    assert status['status'] == 'processing', status
    response = client.post(f'/stop/{fid}')
    assert response.json()['message'] == 'Stopping...', response.text
    for _ in range(100):
        status = client.get(f'/status/{fid}').json()
        if status['status'] == 'stopped':
            break
        time.sleep(0.1)
    assert status['status'] == 'stopped', status
    report = {'frontend_http': page.status_code, 'proxied_health': health,
              'custom_threshold_start': start_http, 'stop_status': status}
    (root / 'verification-live.json').write_text(json.dumps(report, indent=2), encoding='utf-8')
    print(json.dumps(report), flush=True)
