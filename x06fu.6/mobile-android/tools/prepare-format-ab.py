"""Save production hashes and identical video images/timestamps for isolated Android tests."""
import pathlib,json,hashlib,cv2
root=pathlib.Path(__file__).resolve().parents[1]
report=root/'verification-a54/model-format-ab';report.mkdir(parents=True,exist_ok=True)
files=list((root/'app/src/main/java').rglob('*.java'))+list((root/'app/src/main/assets').glob('*'))
files += [root.parent/'train-4/weights/best.pt',root/'dist/SwishAI-Android-debug.apk']
hashes={str(p.relative_to(root) if p.is_relative_to(root) else p):hashlib.sha256(p.read_bytes()).hexdigest() for p in files if p.is_file()}
out=report/'production-before.json'
if not out.exists():out.write_text(json.dumps(hashes,indent=2),encoding='utf-8')
video=pathlib.Path(r'C:\Users\<user>\Desktop\textshot\two_score_three_miss.mp4')
target=root/'app/src/androidTest/assets/format-ab';target.mkdir(parents=True,exist_ok=True)
capture=cv2.VideoCapture(str(video));fps=capture.get(cv2.CAP_PROP_FPS);assert capture.isOpened() and fps>0
rows=[];index=0
while True:
    ok,image=capture.read()
    if not ok:break
    h,w=image.shape[:2];image=cv2.resize(image,(round(w*640/max(w,h)),round(h*640/max(w,h))))
    name=f'{index:05}.jpg';assert cv2.imwrite(str(target/name),image,[cv2.IMWRITE_JPEG_QUALITY,95])
    rows.append(f'{index/fps:.9f}\t{name}');index+=1
capture.release();(target/'frames.tsv').write_text('\n'.join(rows)+'\n',encoding='utf-8')
meta={'video':str(video),'video_sha256':hashlib.sha256(video.read_bytes()).hexdigest(),'source_fps':fps,'frames':index,
      'known_shots':5,'known_made':2,'image_encoding':'JPEG95, max side 640, same decoded bitmaps for all runtimes',
      'input_size':416,'pose_enabled':False,'angles_enabled':False}
(report/'test-conditions.json').write_text(json.dumps(meta,indent=2),encoding='utf-8');print(json.dumps(meta,indent=2))
