"""Full-frame source inference and contact sheets; production files are untouched."""
import pathlib,json,cv2,numpy as np,onnxruntime as ort,importlib.util
spec=importlib.util.spec_from_file_location('reference_audit',pathlib.Path(__file__).with_name('audit-reference-videos.py'))
module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module);infer=module.infer
root=pathlib.Path(__file__).resolve().parents[1]
out=root/'verification-a54/short-flight-20261006';out.mkdir(exist_ok=True)
video=pathlib.Path(r'C:\Users\<user>\Desktop\textshot\投籃4(3-8).mp4')
options=ort.SessionOptions();options.intra_op_num_threads=4
session=ort.InferenceSession(str(root/'app/src/main/assets/basketball.onnx'),options,providers=['CPUExecutionProvider'])
cap=cv2.VideoCapture(str(video));fps=cap.get(cv2.CAP_PROP_FPS);assert cap.isOpened()
tiles=[];index=0
with (out/'full30.jsonl').open('w',encoding='utf-8') as log:
    while True:
        ok,frame=cap.read()
        if not ok:break
        seconds=index/fps;frame=cv2.resize(frame,(640,360));ds=infer(session,frame,416)
        log.write(json.dumps(dict(session='short-flight-05',analysis_token=1,camera_binding=1,source_seconds=seconds,width=640,height=360,detections=ds))+'\n')
        if index%30==0:
            tile=cv2.resize(frame,(320,180));cv2.putText(tile,f'{seconds:.1f}s',(5,20),cv2.FONT_HERSHEY_SIMPLEX,.6,(0,0,255),2);tiles.append(tile)
        index+=1
cap.release()
for page in range((len(tiles)+20)//21):
    canvas=np.zeros((7*180,3*320,3),np.uint8)
    for k,tile in enumerate(tiles[page*21:(page+1)*21]):canvas[k//3*180:(k//3+1)*180,k%3*320:(k%3+1)*320]=tile
    cv2.imwrite(str(out/f'contact-{page}.jpg'),canvas)
print('Frames',index,'FPS',fps,flush=True)
