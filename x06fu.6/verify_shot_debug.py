"""Generate inspectable state snapshots with the real production renderer."""
import sys,json
from pathlib import Path
ROOT=Path(__file__).resolve().parent
sys.path.insert(0,str(ROOT/'BE'))
import cv2,numpy as np
from app import GameStats
from analysis_overlay import AnalysisOverlay
from test_scoring import observations

folder=ROOT/'diagnostics/visual-verification'
folder.mkdir(parents=True,exist_ok=True)
report={}
for name,points in {'made':[(150,60),(150,95),(150,160),(150,220)],
                    'miss':[(150,60),(150,110),(220,160)]}.items():
    stats=GameStats(30);stats.register_shot(0)
    overlay=AnalysisOverlay({'pose':False,'angles':False})
    for i,(x,y) in enumerate(points):
        detections=observations(x,y)
        result=stats.trajectory.update(detections,i/30,1,True,.5)
        if result:stats.register_basket(i,result)
        frame=np.full((720,1280,3),35,dtype=np.uint8)
        overlay.update(frame,detections,stats,i)
        drawn=overlay.draw(frame,detections,stats,i)
        cv2.imwrite(str(folder/f'debug-{name}-{i}.png'),drawn)
    report[name]={'state':stats.trajectory.state,'conditions':stats.trajectory.conditions,'values':stats.trajectory.values,
        'transitions':list(stats.trajectory.transitions),'result':stats.trajectory.result,'reason':stats.trajectory.reason}
assert report['made']['result']=='MADE'
assert report['miss']['result']=='MISS'
(ROOT/'verification-shot-debug.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print(json.dumps(report,indent=2))
