"""Reference replay at 12 source FPS; independent of measured inference throughput."""
import pathlib,cv2
root=pathlib.Path(__file__).resolve().parents[1]
for number,name in [('00','two_score_three_miss'),('06','投籃5(2-4)'),('05','投籃4(3-8)')]:
    out=root/'app/src/androidTest/assets'/('live-rate-'+number);out.mkdir(exist_ok=True)
    cap=cv2.VideoCapture(str(pathlib.Path(r'C:\Users\<user>\Desktop\textshot')/(name+'.mp4')))
    fps=cap.get(cv2.CAP_PROP_FPS);i=0;due=0;rows=[]
    while True:
        ok,frame=cap.read()
        if not ok:break
        t=i/fps;i+=1
        if t+1e-6<due:continue
        due+=1/12;frame=cv2.resize(frame,(640,360));file=f'{i-1:05}.jpg'
        assert cv2.imwrite(str(out/file),frame,[cv2.IMWRITE_JPEG_QUALITY,95])
        rows.append(f'{t:.9f}\t{file}')
    cap.release();(out/'frames.tsv').write_text('\n'.join(rows)+'\n',encoding='utf-8');print(name,len(rows),flush=True)
