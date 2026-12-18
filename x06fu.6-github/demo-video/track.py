import json,numpy as np
FPS=30
d=json.load(open('det.json'))
shots=[(1,0.87,1.80,False),(2,15.43,16.33,False),(3,23.60,24.53,True),(4,41.80,42.70,True)]
hoops=[(x,y,w,h) for r in d for c,p,x,y,w,h in r['full'] if c==3 and p>.45]
H=np.median(np.array(hoops),0);print('hoop',H.round(1))
def balls(i):
    out=[]
    for c,p,x,y,w,h in d[i]['full']+d[i]['crop']:
        if c==0 and p>=.15 and not any(abs(x-o[1])<w*.5 and abs(y-o[2])<w*.5 for o in out):out.append((p,x,y,w))
    return out
res={'video':'投籃(2-4).mp4','fps':FPS,'width':1920,'height':1080,'hoop':{'cx':float(H[0]),'cy':float(H[1]),'w':float(H[2]),'h':float(H[3])},
     'source':'basketball.onnx (YOLO11n) 逐幀偵測：整張 + 左側裁切；最近鄰追蹤；≤4 幀缺口線性內插（interpolated=true）','shots':[]}
for n,tr,tn,made in shots:
    i0=round(tr*FPS);iend=min(len(d)-1,round(tn*FPS)+int(.5*FPS))
    # seed: ball nearest to player release (highest conf ball in i0..i0+2)
    seed=None
    for i in range(i0-2,i0+4):
        b=balls(i)
        if b:seed=(i,max(b)[1],max(b)[2],max(b)[3]);break
    pts=[];last=seed;lastI=seed[0];vel=(0,0)
    pts.append({'f':seed[0],'x':seed[1],'y':seed[2],'conf':None,'interpolated':False})
    for i in range(seed[0]+1,iend+1):
        gap=i-lastI;px,py=last[1]+vel[0]*gap,last[2]+vel[1]*gap
        cand=[(np.hypot(x-px,y-py),p,x,y,w) for p,x,y,w in balls(i)]
        lim=60+40*gap
        cand=[c for c in cand if c[0]<lim]
        if not cand:
            if gap>12:break
            continue
        _,p,x,y,w=min(cand)
        if gap>1 and gap<=5:
            for k in range(1,gap):
                a=k/gap;pts.append({'f':lastI+k,'x':last[1]+(x-last[1])*a,'y':last[2]+(y-last[2])*a,'conf':None,'interpolated':True})
        elif gap>5: pass
        vel=((x-last[1])/gap,(y-last[2])/gap) if len(pts)>1 else ((x-last[1])/gap,(y-last[2])/gap)
        pts.append({'f':i,'x':x,'y':y,'conf':round(p,3),'interpolated':False});last=(i,x,y,w);lastI=i
    for q in pts:q['t']=round(q['f']/FPS,3);q['x']=round(q['x'],1);q['y']=round(q['y'],1)
    apex=min(pts,key=lambda q:q['y'])
    res['shots'].append({'id':n,'release_s':tr,'near_rim_s':tn,'made':made,'points':pts,'apex':{'t':apex['t'],'x':apex['x'],'y':apex['y']}})
    print(n,len(pts),'frames',pts[0]['f'],'-',pts[-1]['f'],'interp',sum(q['interpolated'] for q in pts),'apex',apex['t'],apex['x'],apex['y'],'end',pts[-1]['x'],pts[-1]['y'])
json.dump(res,open('四球追蹤.json','w'),ensure_ascii=False,indent=1)
