"""Engine vs ShotJudge per video, both offsets. Usage: score2.py <dir_off0> <dir_off2>"""
import json, os, sys, glob
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import importlib.util
spec = importlib.util.spec_from_file_location('score', os.path.join(os.path.dirname(os.path.abspath(__file__)), 'score.py'))
src = open(spec.origin, encoding='utf-8').read().split('runs = ')[0]
ns = {}; exec(src, ns); label = ns['label']
dirs = sys.argv[1:]
data = [{os.path.basename(p)[:-5]: json.load(open(p, encoding='utf-8')) for p in glob.glob(os.path.join(d, '*.json'))} for d in dirs]
names = sorted(set().union(*[d.keys() for d in data]))
tot = {k: [0, 0, 0, 0] for k in ('engine', 'judge')}; same = {'engine': 0, 'judge': 0}; both = 0
for n in names:
    lab = label(n)
    if not lab: continue
    s, m, ok = lab; row = []
    for kind, ks, km in (('engine', 'shots', 'made'), ('judge', 'judge_shots', 'judge_made')):
        vals = [(d[n][ks], d[n][km]) if n in d else None for d in data]
        row.append(kind[0] + ':' + ' '.join('-' if v is None else f'{v[0]}/{v[1]}' for v in vals))
        if ok:
            for v in vals:
                if v: a = tot[kind]; a[0] += abs(v[0] - s); a[1] += abs(v[1] - m); a[2] += s; a[3] += m
        if all(vals) and len(vals) > 1 and len(set(vals)) == 1: same[kind] += 1
    if all(n in d for d in data): both += 1
    print(f'{n[:40]:40s} {s:>2d}/{m:<2d}{"" if ok else "?"}  ' + '   '.join(row))
for k, a in tot.items():
    print(f'{k}: shots err {a[0]}/{a[2]} ({100*(1-a[0]/max(1,a[2])):.0f}%)  makes err {a[1]}/{a[3]} ({100*(1-a[1]/max(1,a[3])):.0f}%)  same result at both offsets {same[k]}/{both}')
