"""Visible optical test fixture: real-time clip for the phone's physical rear camera.
No frame injection into Android, no automation of other Windows applications.
"""
import argparse,json,pathlib,time,cv2
p=argparse.ArgumentParser();p.add_argument('--video',required=True);p.add_argument('--folder',required=True);args=p.parse_args()
folder=pathlib.Path(args.folder);folder.mkdir(parents=True,exist_ok=True)
cap=cv2.VideoCapture(args.video);assert cap.isOpened();fps=cap.get(cv2.CAP_PROP_FPS);count=int(cap.get(cv2.CAP_PROP_FRAME_COUNT));ok,first=cap.read();assert ok
window='CameraX optical test clip';cv2.namedWindow(window,cv2.WINDOW_NORMAL);cv2.setWindowProperty(window,cv2.WND_PROP_FULLSCREEN,cv2.WINDOW_FULLSCREEN)
command=folder/'player-command.json';events=folder/'player-events.jsonl'
trial=0;action='pause';start=0;index=0;displayed=0;skipped=0;ended=True;image=first.copy();cv2.imshow(window,image)
print('Physical-camera test player ready; ESC closes.',flush=True)
try:
    while True:
        try:data=json.loads(command.read_text(encoding='utf-8')) if command.exists() else {}
        except (OSError,ValueError):data={}
        if data.get('action')=='close':break
        if data.get('trial',0)!=trial:
            trial=data['trial'];action=data.get('action','pause');start=data.get('start_at',time.time());index=0;displayed=0;skipped=0;ended=False
            cap.set(cv2.CAP_PROP_POS_FRAMES,0);ok,image=cap.read();assert ok;cv2.imshow(window,image)
        elapsed=time.time()-start
        if action=='play' and elapsed>=0 and not ended:
            wanted=min(count-1,int(elapsed*fps))
            if wanted>index:
                if wanted>index+1:skipped+=wanted-index-1;cap.set(cv2.CAP_PROP_POS_FRAMES,wanted)
                ok,next_image=cap.read()
                if ok:image=next_image;index=wanted;displayed+=1;cv2.imshow(window,image)
            if elapsed>=count/fps:
                ended=True
                with events.open('a',encoding='utf-8') as out:out.write(json.dumps({'trial':trial,'video':args.video,'start_wall':start,'end_wall':time.time(),'source_fps':fps,'source_frames':count,'displayed_unique_frames':displayed+1,'desktop_skipped_frames':skipped})+'\n')
                print(f'Trial {trial} finished: displayed {displayed+1}/{count}, skipped {skipped}',flush=True)
        key=cv2.waitKey(5)&255
        if key in (27,ord('q')):break
finally:cap.release();cv2.destroyAllWindows()
