"""Compare replay results with filename labels. Usage: score.py <results_dir> [<results_dir2> ...]"""
import json, os, re, sys, glob

def label(name):
    base = name[:-4] if name.lower().endswith('.mp4') else name
    base = base.replace('.mp4', '')
    fixed = {'two_score_three_miss': (5, 2, True), 'two_score_two_miss': (4, 2, True)}
    if base in fixed: return fixed[base]
    m = re.match(r'投籃\d+\((\d+)-(\d+)\)', base)          # unconfirmed guess: makes-shots
    if m: return int(m.group(2)), int(m.group(1)), False
    shots = makes = 0
    for seg in re.split(r'-(?=視角)', base):
        m = re.match(r'視角\d+_位子\d+_出手(\d+)-?_(.*)$', seg)
        if not m: return None
        n = int(m.group(1)); idx = [x for x in m.group(2).split('-') if x.isdigit()]
        shots += n; makes += len(idx)
    return shots, makes, True

def load(d):
    return {os.path.basename(p)[:-5]: json.load(open(p, encoding='utf-8')) for p in glob.glob(os.path.join(d, '*.json'))}

runs = [(os.path.basename(d.rstrip('/')), load(d)) for d in sys.argv[1:]]
names = sorted(set().union(*[r.keys() for _, r in runs]))
print(f"{'video':48s} {'truth':>7s} " + ' '.join(f'{t[:22]:>22s}' for t, _ in runs))
tot = {t: [0, 0, 0, 0] for t, _ in runs}
for n in names:
    lab = label(n)
    if not lab: continue
    s, m, confirmed = lab
    cells = []
    for t, r in runs:
        if n not in r: cells.append(f'{"-":>22s}'); continue
        rs, rm = r[n]['shots'], r[n]['made']
        cells.append(f'{rs:>3d}/{rm:<3d} (Δ{rs-s:+d}/{rm-m:+d})'.rjust(22))
        if confirmed:
            a = tot[t]; a[0] += abs(rs - s); a[1] += abs(rm - m); a[2] += s; a[3] += m
    print(f'{n[:48]:48s} {s:>3d}/{m:<3d}' + ('' if confirmed else '?') + ' ' + ' '.join(cells))
print()
for t, a in tot.items():
    print(f'{t}: confirmed videos  shots |err| {a[0]} of {a[2]}  ({100*(1-a[0]/max(1,a[2])):.0f}% count accuracy)   makes |err| {a[1]} of {a[3]}  ({100*(1-a[1]/max(1,a[3])):.0f}%)')
