from pathlib import Path
import sys,json,cv2
sys.path.insert(0,str(Path(__file__).resolve().parent/'BE'))
from analysis_overlay import PoseDetector,arm_angles
source=Path('diagnostics/890289c7-bf2f-43b6-9885-4643b38adb0a/input.mp4')
reader=cv2.VideoCapture(str(source));pose=PoseDetector();report=[]
for seconds in (0,2,4,4.3,4.5,5,8,8.3,8.5,9,12):
    reader.set(cv2.CAP_PROP_POS_MSEC,seconds*1000);ok,frame=reader.read()
    if not ok:continue
    poses=pose.detect(frame,seconds)
    report.append({'time':seconds,'poses':len(poses),'arms':[{'left':[list(p[i]) for i in (11,13,15)],'right':[list(p[i]) for i in (12,14,16)],'left_angles':arm_angles([p[i] for i in (11,13,15)]),'right_angles':arm_angles([p[i] for i in (12,14,16)])} for p in poses]})
reader.release();pose.close();Path('pose-diagnostics.json').write_text(json.dumps(report,indent=2),encoding='utf-8')
print([(r['time'],r['poses'],[(a['left_angles'],a['right_angles']) for a in r['arms']]) for r in report])
