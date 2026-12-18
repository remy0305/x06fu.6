import cv2,numpy as np,pathlib
out=pathlib.Path('verification-a54/short-flight-20261006');out.mkdir(exist_ok=True)
cap=cv2.VideoCapture(r'C:\Users\<user>\Desktop\textshot\投籃4(3-8).mp4')
for page in range(4):
    canvas=np.zeros((7*180,3*320,3),np.uint8)
    for k in range(21):
        t=page*10.5+k*.5;cap.set(cv2.CAP_PROP_POS_MSEC,t*1000);ok,frame=cap.read()
        if not ok:continue
        tile=cv2.resize(frame,(320,180));cv2.putText(tile,f'{t:.2f}s',(5,20),cv2.FONT_HERSHEY_SIMPLEX,.6,(0,0,255),2)
        canvas[k//3*180:(k//3+1)*180,k%3*320:(k%3+1)*320]=tile
    cv2.imwrite(str(out/f'half-second-{page}.jpg'),canvas)
cap.release()
