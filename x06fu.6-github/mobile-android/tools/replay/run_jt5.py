import subprocess, sys, os
here = os.path.dirname(os.path.abspath(__file__)); off = sys.argv[1]
with open(os.path.join(here, f'jt5-{off}.log'), 'a', encoding='utf-8') as log:
    for f in ['two_score', '視角3_位子', '視角5']:
        subprocess.call([sys.executable, 'run_replay2.py', '8', 'jt5', f, 'replay2h.jar', '640', off], cwd=here, stdout=log, stderr=log)
open(os.path.join(here, f'jt5-{off}.done'), 'w').write('done')
