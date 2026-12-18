import cv2,numpy as np,onnxruntime as ort,json,sys
S=416
so=ort.SessionOptions();so.intra_op_num_threads=2
sess=ort.InferenceSession('/home/claude/npu/basketball.onnx',so)
def det(img):
    h,w=img.shape[:2];s=min(S/w,S/h);nw,nh=round(w*s),round(h*s)
    c=np.full((S,S,3),114,np.uint8);x0,y0=(S-nw)//2,(S-nh)//2
    c[y0:y0+nh,x0:x0+nw]=cv2.resize(img,(nw,nh),interpolation=cv2.INTER_AREA)
    a=cv2.cvtColor(c,cv2.COLOR_BGR2RGB).transpose(2,0,1)[None].astype(np.float32)/255
    y=sess.run(None,{'images':a})[0][0]
    out=[]
    for cls in range(5):
        sc=y[4+cls];idx=np.where(sc>0.1)[0]
        if not len(idx):continue
        b=y[:4,idx].T;boxes=[[ (bx-bw/2-x0)/s,(by-bh/2-y0)/s,bw/s,bh/s] for bx,by,bw,bh in b]
        keep=cv2.dnn.NMSBoxes(boxes,sc[idx].tolist(),0.1,0.5)
        for k in np.array(keep).flatten()[:8]:
            bx,by,bw,bh=boxes[k];out.append([cls,float(sc[idx][k]),float(bx+bw/2),float(by+bh/2),float(bw),float(bh)])
    return out
cap=cv2.VideoCapture('src.mp4');res=[];i=0
while True:
    ok,f=cap.read()
    if not ok:break
    a=det(f);b=[[c,p,x+200,y,w,h] for c,p,x,y,w,h in det(f[:,200:1280])];res.append({'full':a,'crop':b});i+=1
json.dump(res,open(f'det.json','w'))
print(i)
