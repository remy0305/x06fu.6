"""Build a factual comparison of completed phone optical tests and filename labels."""
import json
import pathlib
import re
import sys

root = pathlib.Path(__file__).resolve().parent.parent
suite = root / 'verification-a54/optical-reference-suite'
rows = [json.loads(line) for line in (suite / 'results.jsonl').read_text(encoding='utf-8').splitlines()]
latest_hash = sys.argv[1] if len(sys.argv)>1 else next(row['apk_sha256'] for row in reversed(rows) if row.get('apk_sha256'))
accepted = {}
for row in rows:
    if (row.get('run_id') != '20261206-082629' and row.get('apk_sha256') == latest_hash and row.get('instrumentation_ok') and row.get('phone_result')
            and row.get('skipped_screen_frames') == 0 and not row.get('read_failure', False)
            and (row.get('source_frames') is None or row.get('last_frame', -1) >= row['source_frames'] - 2)):
        accepted[row['file']] = row
videos = sorted((root.parent.parent / '進球').glob('*.mp4'))
lines = ['# x06fu.6 手機拍螢幕測試', '', '檔名提供對照數，尚未完成影片逐球人工核實。播放副本與原影片影格數、幀率及時長一致；手機拍攝螢幕與球場實拍條件不同。預覽圖片只記錄測試開始時的取景，不保證全程沒有遮擋。', '',
         f'測試 APK SHA-256：`{latest_hash}`', '', '| 影片 | 檔名出手／進球 | 手機出手／進球 | 差異（手機－檔名） | 分析 FPS |', '|---|---:|---:|---:|---:|']
for video in videos:
    segments = re.findall(r'出手(\d+)[_-]+([0-9]+(?:-[0-9]+)*)', video.stem)
    if not segments:
        raise ValueError(f'無法解析檔名：{video.name}')
    shots = sum(int(n) for n, _ in segments)
    made = sum(len(m.split('-')) for _, m in segments)
    row = accepted.get(video.name)
    if row:
        actual = row['phone_result']
        values = f"{actual['shots']}／{actual['made']} | {actual['shots']-shots:+d}／{actual['made']-made:+d} | {actual['analysis_fps']:.1f}"
    else:
        values = '未完成 | — | —'
    lines.append(f'| {video.name} | {shots}／{made} | {values} |')
lines += ['', '只列完整跑完、播放器零掉幀的結果。總數一致也不代表每球判定正確；沒有把未完成或手機中斷的結果計為通過。', '']
target = suite / '手機實測比較.md'
target.write_text('\n'.join(lines), encoding='utf-8')
print(target)
