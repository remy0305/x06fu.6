import cv2,pathlib
root=pathlib.Path(__file__).resolve().parents[1];out=root/'app/src/androidTest/assets/reference-05';out.mkdir(exist_ok=True)
cap=cv2.VideoCapture(r'C:\Users\<user>\Desktop\textshot\投籃4(3-8).mp4');fps=cap.get(cv2.CAP_PROP_FPS);i=0;due=0;rows=[]
while True:
    ok,frame=cap.read()
    if not ok:break
    t=i/fps;i+=1
    if t+1e-6<due:continue
    due+=1/7;frame=cv2.resize(frame,(640,360));name=f'{i-1:05}.jpg';assert cv2.imwrite(str(out/name),frame,[cv2.IMWRITE_JPEG_QUALITY,95]);rows.append(f'{t:.9f}\t{name}')
cap.release();(out/'frames.tsv').write_text('\n'.join(rows)+'\n',encoding='utf-8');print('Prepared',len(rows),'frames')
