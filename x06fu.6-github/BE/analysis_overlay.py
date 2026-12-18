"""Per-video identity-aware trail, MediaPipe arms, release measurements and overlays."""
from collections import deque
from pathlib import Path
from functools import lru_cache
import math
import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
POSE_PATH = ROOT / 'mobile-android/app/src/main/assets/pose_landmarker_lite.task'
COLORS = {0: (0,255,255), 1: (0,215,255), 2: (255,120,40), 3: (255,255,0), 4: (220,60,220)}
LABELS = {0:'籃球',1:'框內球',2:'球員',3:'籃框',4:'投籃者'}
STATE_COLORS={'正常偵測':(255,120,40),'疑似投籃，等待判定':(220,60,220),'確認進球':(60,240,60),'確認未進':(60,60,240),'無法判定':(190,190,190)}

@lru_cache(maxsize=8)
def font(size):
    for candidate in ('C:/Windows/Fonts/msjh.ttc','C:/Windows/Fonts/msjhbd.ttc','/usr/share/fonts/truetype/noto/NotoSansCJK-Regular.ttc'):
        if Path(candidate).exists(): return ImageFont.truetype(candidate,size)
    return ImageFont.load_default()

def draw_text(frame, lines, origin=(15,15), size=22):
    """Render all Chinese labels in one conversion rather than per-label copies."""
    image=Image.fromarray(cv2.cvtColor(frame,cv2.COLOR_BGR2RGB)); draw=ImageDraw.Draw(image)
    for text,x,y,color in lines:
        draw.text((max(0,x),max(0,y)),text,font=font(size),fill=tuple(reversed(color)),stroke_width=1,stroke_fill=(0,0,0))
    frame[:]=cv2.cvtColor(np.array(image),cv2.COLOR_RGB2BGR)

def arm_angles(arm):
    if arm is None or any(p[2]<.6 for p in arm): return None,None
    shoulder,elbow,wrist=[np.array(p[:2],float) for p in arm]
    a,b=shoulder-elbow,wrist-elbow
    den=np.linalg.norm(a)*np.linalg.norm(b)
    if den<1 or np.linalg.norm(b)<1:return None,None
    angle=math.degrees(math.acos(float(np.clip(np.dot(a,b)/den,-1,1))))
    forearm=math.degrees(math.atan2(-b[1],abs(b[0])))
    return angle,forearm

class BallTrail:
    def __init__(self):self.points=deque();self.identity=0
    def clear(self):self.points.clear();self.identity+=1
    def update(self,detections,t,w,h):
        if self.points and t-self.points[-1][0]>.65:self.clear()
        balls=[d for d in detections if d['class']==0 and d['confidence']>=.15]
        unique=[]
        for d in sorted(balls,key=lambda b:-b['confidence']):
            x1,y1,x2,y2=d['box'];area=(x2-x1)*(y2-y1)
            duplicate=False
            for other in unique:
                a,b,c,e=other['box'];overlap=max(0,min(x2,c)-max(x1,a))*max(0,min(y2,e)-max(y1,b))
                if overlap/max(1,area+(c-a)*(e-b)-overlap)>.25:duplicate=True;break
            if not duplicate:unique.append(d)
        balls=unique
        if not balls:return None
        center=lambda d:((d['box'][0]+d['box'][2])/2,(d['box'][1]+d['box'][3])/2)
        if not self.points:
            if len(balls)!=1:return None
            selected=balls[0]
        else:
            pt=self.points[-1];distance=lambda d:math.dist(pt[1:3],center(d))
            balls.sort(key=distance);gate=math.hypot(w,h)*(.06+min(.2,(t-pt[0])*1.2))
            if distance(balls[0])>gate:return None
            if len(balls)>1 and distance(balls[1])-distance(balls[0])<max(10,balls[0]['box'][2]-balls[0]['box'][0]):
                self.clear();return None
            selected=balls[0]
        x,y=center(selected);point=(t,x,y);self.points.append(point)
        while self.points and t-self.points[0][0]>1.5:self.points.popleft()
        return point

class PoseDetector:
    def __init__(self):
        if not POSE_PATH.is_file():raise RuntimeError('MediaPipe model missing: '+str(POSE_PATH))
        import mediapipe as mp
        self.mp=mp
        options=mp.tasks.vision.PoseLandmarkerOptions(base_options=mp.tasks.BaseOptions(model_asset_path=str(POSE_PATH)),
            running_mode=mp.tasks.vision.RunningMode.VIDEO,num_poses=3,min_pose_detection_confidence=.5,
            min_pose_presence_confidence=.5,min_tracking_confidence=.5)
        self.model=mp.tasks.vision.PoseLandmarker.create_from_options(options)
        crop_options=mp.tasks.vision.PoseLandmarkerOptions(base_options=mp.tasks.BaseOptions(model_asset_path=str(POSE_PATH)),
            running_mode=mp.tasks.vision.RunningMode.IMAGE,num_poses=1,min_pose_detection_confidence=.5,
            min_pose_presence_confidence=.5,min_tracking_confidence=.5)
        self.crop_model=mp.tasks.vision.PoseLandmarker.create_from_options(crop_options)
        self.last_ms=-1
    def detect(self,frame,t):
        self.last_ms=max(self.last_ms+1,round(t*1000))
        image=self.mp.Image(image_format=self.mp.ImageFormat.SRGB,data=cv2.cvtColor(frame,cv2.COLOR_BGR2RGB))
        result=self.model.detect_for_video(image,self.last_ms)
        h,w=frame.shape[:2]
        return [[(p.x*w,p.y*h,min(p.visibility,p.presence)) for p in pose] for pose in result.pose_landmarks]
    def detect_crop(self,frame,box):
        h,w=frame.shape[:2];x1,y1,x2,y2=box;pw=x2-x1;ph=y2-y1
        x1,y1=max(0,int(x1-pw*.15)),max(0,int(y1-ph*.1));x2,y2=min(w,int(x2+pw*.15)),min(h,int(y2+ph*.1))
        if x2-x1<20 or y2-y1<20:return []
        crop=cv2.cvtColor(frame[y1:y2,x1:x2],cv2.COLOR_BGR2RGB)
        result=self.crop_model.detect(self.mp.Image(image_format=self.mp.ImageFormat.SRGB,data=crop))
        return [[(p.x*(x2-x1)+x1,p.y*(y2-y1)+y1,min(p.visibility,p.presence)) for p in pose] for pose in result.pose_landmarks]
    def close(self):self.model.close();self.crop_model.close()

class AnalysisOverlay:
    DEBUG_VISUALIZATION = True
    DEFAULTS={'debug':DEBUG_VISUALIZATION,'boxes':True,'trail':True,'hud':True,'pose':True,'angles':True,'hand':'right'}
    @staticmethod
    def panel_width(width):
        return max(420, int(width*.5)//2*2)
    def __init__(self,options=None,display_thresholds=None):
        self.options={**self.DEFAULTS,**(options or {})}
        self.display_thresholds=display_thresholds or {0:.15,1:.25,2:.5,3:.5,4:.5}
        self.trail=BallTrail();self.records=[];self.history=deque();self.arm=None
        self.current=(None,None);self.smooth=(None,None);self.state='正常偵測';self.state_time=-100
        self.near=None;self.separating=0;self.release=None;self.pose_identity=None
        self.last_pose=0;self.detector=None
        if self.options['pose'] or self.options['angles']:self.detector=PoseDetector()
    def close(self):
        if self.detector:self.detector.close()
    def select_arm(self,poses,detections,ball,t):
        indices=(11,13,15) if self.options['hand']=='left' else (12,14,16)
        shooters=[d for d in detections if d['class']==4 and d['confidence']>=.25]
        choices=[]
        for pose in poses:
            arm=[pose[i] for i in indices]
            if arm_angles(arm)[0] is None:continue
            torso=pose[11:13]+pose[23:25];cx=sum(p[0] for p in torso)/4;cy=sum(p[1] for p in torso)/4
            # Match each complete pose to one shooter box. Never splice landmarks between people.
            matching=[d for d in shooters if d['box'][0]<=cx<=d['box'][2] and d['box'][1]<=cy<=d['box'][3]]
            if matching:priority=-max(d['confidence'] for d in matching)*10000
            elif ball:priority=math.dist(arm[2][:2],ball[1:3])
            elif len(poses)==1:priority=0
            else:continue
            choices.append((priority,arm,(cx,cy)))
        if not choices:self.arm=None;self.near=None;return
        choices.sort(key=lambda p:p[0])
        ambiguity=1500 if len(choices)>1 and choices[1][0]<0 else 15
        if len(choices)>1 and abs(choices[0][0]-choices[1][0])<ambiguity:self.arm=None;self.near=None;return
        _,arm,center=choices[0]
        if self.pose_identity and math.dist(center,self.pose_identity)>max(60,math.dist(arm[0][:2],arm[1][:2])*2):
            self.history.clear();self.near=None;self.smooth=(None,None)
        self.pose_identity=center;self.arm=arm;self.current=arm_angles(arm)
        self.smooth=tuple(raw if prev is None else .6*prev+.4*raw for prev,raw in zip(self.smooth,self.current))
        self.history.append((t,arm,self.current,self.trail.identity))
        while self.history and t-self.history[0][0]>.5:self.history.popleft()
    def add_record(self,stats,t,source):
        while len(self.records)<stats.shots_attempted:
            self.records.append({'shot':len(self.records)+1,'time_seconds':round(t,3),'source':source,
                'result':'無法判定','release_time':None,'elbow_angle':None,'forearm_elevation_2d':None,'initial_ball_angle_2d':None})
            self.state='疑似投籃，等待判定';self.state_time=t
    def freeze_release(self,sample,release_time,stats,t,frame_idx,source):
        shoulder,elbow,wrist=sample[1]
        if sample[2][1]<=0 or wrist[1]>shoulder[1]+.15*math.dist(elbow[:2],wrist[:2]):
            return  # A rising bounce near a lowered hand is not a shooting release.
        associated=stats.shot_open(frame_idx) and (t-stats.last_shot_frame/stats.fps<=1.5 or
            stats.shot_latched and t-stats.last_shot_signal<=.3)
        if not associated and not stats.register_shot(frame_idx):return
        self.add_record(stats,t,source)
        if not self.records or not stats.shot_open(frame_idx):return
        record=self.records[-1]
        if record['release_time'] is None:
            record.update(release_time=round(release_time,3),elbow_angle=round(sample[2][0],2),forearm_elevation_2d=round(sample[2][1],2),release_method=source)
            self.release=(record,self.trail.identity,t)
        stats.shot_latched=True;stats.last_shot_signal=t
    def backtrack_late_ball(self,stats,t,frame_idx,w,h):
        # A short extrapolation may recover contact before the first visible ball.
        # Require rising, consistent motion and a recent complete arm belonging to this identity.
        pts=list(self.trail.points)[:4]
        if len(pts)<3 or pts[-1][0]-pts[0][0]<.06 or pts[-1][0]-pts[0][0]>.3:return
        associated=stats.shot_open(frame_idx) and (t-stats.last_shot_frame/stats.fps<=1.5 or
            stats.shot_latched and t-stats.last_shot_signal<=.3)
        if self.records and self.records[-1]['release_time'] is not None and associated:return
        times=np.array([p[0]-pts[0][0] for p in pts]);xs=np.array([p[1] for p in pts]);ys=np.array([p[2] for p in pts])
        vx,ix=np.polyfit(times,xs,1);vy,iy=np.polyfit(times,ys,1)
        if vy>=0 or any(b[2]>=a[2] for a,b in zip(pts,pts[1:])):return
        residual=np.sqrt(np.mean((xs-(ix+vx*times))**2+(ys-(iy+vy*times))**2))
        if residual>max(3,math.hypot(w,h)*.005):return
        candidates=[]
        for sample in self.history:
            dt=sample[0]-pts[0][0]
            if not -.18<=dt<0 or sample[3]!=self.trail.identity or sample[2][1]<=0:continue
            wrist=sample[1][2];contact=max(12,math.dist(sample[1][1][:2],wrist[:2])*.5)
            projected=(ix+vx*dt,iy+vy*dt)
            if math.dist(projected,wrist[:2])<contact and math.dist(pts[0][1:3],wrist[:2])>contact*1.5:
                candidates.append((math.dist(projected,wrist[:2]),sample))
        if candidates:
            _,sample=min(candidates,key=lambda p:p[0]);self.freeze_release(sample,sample[0],stats,t,frame_idx,'短時間球路回推與姿勢紀錄')
    def update(self,frame,detections,stats,frame_idx):
        t=frame_idx/stats.fps;h,w=frame.shape[:2]
        ball=self.trail.update(detections,t,w,h)
        if self.detector:
            poses=self.detector.detect(frame,t);self.select_arm(poses,detections,ball,t)
            if self.arm is None:
                players=[d for d in detections if d['class'] in (2,4) and d['confidence']>=(.25 if d['class']==4 else .5)]
                shooters=[d for d in players if d['class']==4]
                candidates=shooters or players
                if candidates:
                    candidates.sort(key=lambda d:-d['confidence'])
                    candidate=candidates[0]
                    # A crop is supplementary and still requires all three reliable joints.
                    if len(candidates)==1 or shooters and (len(shooters)==1 or shooters[0]['confidence']-shooters[1]['confidence']>.15):
                        crop_poses=self.detector.detect_crop(frame,candidate['box'])
                        self.select_arm(crop_poses,[candidate],ball,t)
        if self.arm is None:self.current=self.smooth=(None,None)
        self.add_record(stats,t,'YOLO 投籃動作或確認穿框')
        if ball and self.arm and self.history:
            length=math.dist(self.arm[1][:2],self.arm[2][:2]);contact=max(12,length*.5)
            distance=math.dist(ball[1:3],self.arm[2][:2])
            if distance<contact:self.near=(t,self.trail.identity,distance);self.separating=0
            elif self.near and self.near[1]==self.trail.identity and t-self.near[0]<=.45 and len(self.trail.points)>1:
                upward=ball[2]<self.trail.points[-2][2]
                self.separating=self.separating+1 if distance>contact*1.5 and distance>self.near[2]+contact*.4 and upward else 0
                if self.separating>=2:
                    candidates=[p for p in self.history if p[0]<=self.near[0]+.04 and p[3]==self.trail.identity]
                    if candidates:
                        # Associate the release with an already-counted recent shot, never add twice.
                        self.freeze_release(candidates[-1],self.near[0],stats,t,frame_idx,'球與手腕連續分離')
                    self.near=None;self.separating=0
        if ball and self.near is None and self.history:self.backtrack_late_ball(stats,t,frame_idx,w,h)
        if self.release and self.release[1]==self.trail.identity:
            record=self.release[0]
            pts=[p for p in self.trail.points if record['release_time']<=p[0]<=record['release_time']+.35]
            if record['initial_ball_angle_2d'] is None and len(pts)>=3 and pts[-1][0]-pts[0][0]>=.06:
                times=np.array([p[0] for p in pts]);times-=times[0]
                vx=float(np.polyfit(times,[p[1] for p in pts],1)[0]);vy=float(np.polyfit(times,[p[2] for p in pts],1)[0])
                if vy<0 and math.hypot(vx,vy)*.1>math.hypot(w,h)*.003:
                    record['initial_ball_angle_2d']=round(math.degrees(math.atan2(-vy,abs(vx))),2)
        if stats.scored_shot and stats.scored_shot<=len(self.records):
            record=self.records[stats.scored_shot-1]
            if record['result']!='確認進球':record['result']='確認進球';self.state='確認進球';self.state_time=t
        if self.records and stats.trajectory.result == 'MISS' and stats.shot_open(frame_idx):
            self.records[-1]['result']='確認未進'
            self.records[-1]['reason']=stats.trajectory.reason
            self.state='確認未進';self.state_time=t
        if t-self.state_time>3:
            unresolved=self.records and self.records[-1]['result']=='無法判定'
            self.state='疑似投籃，等待判定' if stats.shot_open(frame_idx) and unresolved else ('無法判定' if unresolved else '正常偵測')
        return self.state
    def draw(self,frame,detections,stats,frame_idx):
        h,w=frame.shape[:2];size=max(16,min(26,w//45));lines=[]
        debug = self.options['debug']
        if debug and self.options['boxes']:
            for d in detections:
                c=d['class'];threshold=self.display_thresholds.get(c,.5)
                if d['confidence']<threshold:continue
                x1,y1,x2,y2=map(int,d['box']);color=COLORS.get(c,(255,255,255))
                cv2.rectangle(frame,(x1,y1),(x2,y2),color,2)
                if c in (0,3):cv2.circle(frame,((x1+x2)//2,(y1+y2)//2),4,color,-1)
                name={0:'Ball',3:'Basket'}.get(c,LABELS.get(c,str(c)))
                lines.append((f"{name} {d['confidence']:.2f}",x1,max(0,y1-size-3),color))
        if debug and self.options['trail']:
            points=list(self.trail.points)
            if self.release and self.release[1]==self.trail.identity:
                points=[p for p in points if p[0]>=self.release[0]['release_time']]
            for a,b in zip(points,points[1:]):cv2.line(frame,tuple(map(int,a[1:3])),tuple(map(int,b[1:3])),(0,255,255),2)
        if self.options['pose'] and self.arm:
            pts=[tuple(map(int,p[:2])) for p in self.arm]
            for a,b in zip(pts,pts[1:]):cv2.line(frame,a,b,(255,170,50),3)
            for p in pts:cv2.circle(frame,p,5,(255,255,255),-1)
        if self.options['hud']:
            cv2.rectangle(frame,(8,8),(min(w-8,650),12+size*4),(25,25,25),-1)
            lines += [(f'投籃 {stats.shots_attempted}　進球 {stats.baskets_made}　命中率 {stats.accuracy:.1f}%',15,15,(255,255,255)),
                      (self.state,15,15+size*1.5,STATE_COLORS[self.state])]
        if self.options['angles']:
            fmt=lambda a:'無法判定' if a is None else f'{a:.1f}°'
            y=15+size*4.5
            lines += [(f'目前手肘 {fmt(self.smooth[0])}　前臂仰角（2D）{fmt(self.smooth[1])}',15,y,(255,255,255))]
            r=self.records[-1] if self.records else None
            anchor=self.release[2] if self.release and self.release[0] is r else r['time_seconds'] if r else -100
            if r and frame_idx/stats.fps-anchor<=4:
                lines += [(f"出手 #{r['shot']}：手肘 {fmt(r['elbow_angle'])}　前臂 {fmt(r['forearm_elevation_2d'])}",15,y+size*1.5,(255,230,80)),
                          (f"初始球路角度（2D）：{fmt(r['initial_ball_angle_2d'])}",15,y+size*3,(255,230,80))]
            lines += [('二維估計受拍攝方向影響；建議側面、肩肘腕清楚可見',15,h-size*2,(200,200,200))]
        draw_text(frame,lines,size=size)
        if debug:
            trajectory=stats.trajectory
            points=list(trajectory.path)
            for a,b in zip(points,points[1:]):
                cv2.line(frame,tuple(map(int,a[1:3])),tuple(map(int,b[1:3])),(80,255,160),2)
            for p in points:cv2.circle(frame,tuple(map(int,p[1:3])),3,(80,255,160),-1)
            if trajectory.hoop and frame_idx/stats.fps-trajectory.hoop_seen<=1:
                x1,y1,x2,y2=trajectory.hoop;cx=(x1+x2)/2;hw=x2-x1;hh=y2-y1
                left,right=int(cx-.55*hw),int(cx+.55*hw)
                entry,center,exit_line=y1-.1*hh,y1+.5*hh,y2+.1*hh
                cv2.rectangle(frame,(left,int(entry)),(right,int(exit_line)),(70,180,70),2)
                cv2.putText(frame,'Scoring Zone',(left,int(entry)-8),cv2.FONT_HERSHEY_SIMPLEX,.45,(70,230,70),1)
                for label,y,color in [('Entry',entry,(0,220,255)),('Center',center,(255,220,0)),('Exit',exit_line,(60,255,60))]:
                    cv2.line(frame,(left,int(y)),(right,int(y)),color,2)
                    cv2.putText(frame,label,(right+4,int(y)),cv2.FONT_HERSHEY_SIMPLEX,.45,color,1)
                cv2.circle(frame,(int(cx),int(center)),5,(255,255,0),-1)
            # Append a readable panel so diagnostics never obscure the ball or pose.
            panel_width=self.panel_width(w)
            panel=np.zeros((h,panel_width,3),dtype=np.uint8)
            entries=trajectory.debug_lines()
            misses=sum(r['result']=='確認未進' for r in self.records)
            entries.insert(0,f'Shots: {stats.shots_attempted} Made: {stats.baskets_made} Miss: {misses} FG: {stats.accuracy:.1f}%')
            row=max(10,min(44,(h-20)//max(1,len(entries)+2)))
            for i,line in enumerate(entries):
                if len(line)>55:line=line[:55]
                cv2.putText(panel,line,(8,row+i*row),cv2.FONT_HERSHEY_SIMPLEX,min(1,row/28),(230,230,230),1,cv2.LINE_AA)
            # draw() historically mutates its argument; caller uses returned expanded frame.
            return np.concatenate((frame,panel),axis=1)
        return frame
