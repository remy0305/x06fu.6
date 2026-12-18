import json,pathlib,subprocess,sys,cv2,numpy as np
root=pathlib.Path(__file__).resolve().parents[1];out=root/'verification-a54/short-flight-20261006'
rows=[json.loads(x) for x in (out/'full30.jsonl').read_text().splitlines()]
with (out/'phase-input.jsonl').open('w',encoding='utf-8') as target:
    for rate in (30,12,7):
        for phase in ((0,) if rate==30 else (0,.25,.5,.75)):
            due=phase/rate
            for r in rows:
                if r['source_seconds']+1e-6<due:continue
                row=dict(r,session=f'fps{rate}-phase{phase}');target.write(json.dumps(row)+'\n');due+=1/rate
with (out/'phase-replay.txt').open('w',encoding='utf-8') as target:
    subprocess.run([sys.executable,str(root/'tools/replay-shot-log.py'),str(out/'phase-input.jsonl'),'--arc-details'],stdout=target,check=True)
windows=[(.0,1.9),(9.4,11.3),(12.5,14.4),(17.1,19.0),(21.8,23.7),(26.2,28.1),(33.7,35.6),(39.3,41.2)]
cap=cv2.VideoCapture(r'C:\Users\<user>\Desktop\textshot\投籃4(3-8).mp4');sheets=[np.zeros((5*180,4*320,3),np.uint8) for _ in windows];i=0
while True:
    ok,frame=cap.read()
    if not ok:break
    t=i/30
    for shot,(start,end) in enumerate(windows):
        k=round((t-start)*10)
        if 0<=k<20 and abs(t-(start+k*.1))<.01:
            tile=cv2.resize(frame,(320,180));cv2.putText(tile,f'{t:.2f}s',(4,20),cv2.FONT_HERSHEY_SIMPLEX,.6,(0,0,255),2)
            sheets[shot][k//4*180:(k//4+1)*180,k%4*320:(k%4+1)*320]=tile
    i+=1
cap.release()
for i,s in enumerate(sheets):cv2.imwrite(str(out/f'shot-{i+1}.jpg'),s)
print((out/'phase-replay.txt').read_text(encoding='utf-8').splitlines()[-2:])
