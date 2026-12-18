"""比較 ReplayStrict 的結果與檔名標記。
用法：score_strict.py <結果資料夾> <標籤1> <標籤2> ...
結果檔名為 <影片名>-<標籤>.json（例：視角3_位子3_出手6_2-6-legacy.json）。
App 畫面顯示的是 judge（投 / 進）。檔名標記規則同 score.py：視角X_位子Y_出手N_a-b-c → N 投，進球數 = 連字號後的號碼個數。
"""
import json, os, re, sys, glob

def label(base):
    fixed = {'two_score_three_miss': (5, 2), 'two_score_two_miss': (4, 2)}
    if base in fixed: return fixed[base]
    shots = makes = 0
    for seg in re.split(r'-(?=視角)', base.replace('.mp4', '')):
        m = re.match(r'視角\d+_位子\d+_出手(\d+)-?_(.*)$', seg)
        if not m: return None
        shots += int(m.group(1)); makes += len([x for x in m.group(2).split('-') if x.isdigit()])
    return shots, makes

folder, tags = sys.argv[1], sys.argv[2:]
rows = {}
for tag in tags:
    for p in glob.glob(os.path.join(folder, f'*-{tag}.json')):
        base = os.path.basename(p)[:-len(f'-{tag}.json')]
        rows.setdefault(base, {})[tag] = json.load(open(p, encoding='utf-8'))
print(f'{"影片":44s} {"正解":>6s} ' + ' '.join(f'{t:>16s}' for t in tags))
tot = {t: [0, 0, 0, 0, 0] for t in tags}
for base in sorted(rows):
    lab = label(base); cells = []
    for t in tags:
        r = rows[base].get(t)
        if not r: cells.append(f'{"-":>16s}'); continue
        s, m = r['judge_shots'], r['judge_made']
        cells.append((f'{s}/{m}' + (f' ({s - lab[0]:+d}/{m - lab[1]:+d})' if lab else '')).rjust(16))
        if lab:
            a = tot[t]; a[0] += abs(s - lab[0]); a[1] += abs(m - lab[1]); a[2] += lab[0]; a[3] += lab[1]; a[4] += max(0, s - lab[0])
    print(f'{base[:44]:44s} {(f"{lab[0]}/{lab[1]}" if lab else "?"):>6s} ' + ' '.join(cells))
print()
for t, a in tot.items():
    print(f'{t}: 出手數誤差 {a[0]}／{a[2]}（{100 * (1 - a[0] / max(1, a[2])):.0f}%），其中多算 {a[4]}；進球數誤差 {a[1]}／{a[3]}（{100 * (1 - a[1] / max(1, a[3])):.0f}%）')
