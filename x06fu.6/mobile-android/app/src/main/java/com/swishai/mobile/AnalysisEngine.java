package com.swishai.mobile;

import java.util.*;

/** All times are source timestamps, never assumed camera FPS. Coordinates are upright pixels. */
public final class AnalysisEngine {
    public static final String[] LABELS={"籃球","框內球","球員","籃框","投籃者"};
    public record Detection(int cls, float confidence, float x1,float y1,float x2,float y2) {
        public float x(){return (x1+x2)/2;} public float y(){return (y1+y2)/2;}
        public float width(){return x2-x1;} public float height(){return y2-y1;}
    }
    public record Point(double t,float x,float y) {}
    public record Joint(float x,float y,float confidence) {}
    public record Arm(Joint shoulder,Joint elbow,Joint wrist) {
        public boolean valid(){return reliable(shoulder)&&reliable(elbow)&&reliable(wrist);}
        private static boolean reliable(Joint point){return point.confidence>=.6&&Float.isFinite(point.x)&&Float.isFinite(point.y);}
    }
    public static final class Shot {
        public int id; public double time; public String outcome="無法判定", source;
        public Double elbow, forearm, trajectory; public Double releaseTime; public String releaseMethod; public double confirmedAt;
        Shot(int id,double time,String source){this.id=id;this.time=time;this.source=source;}
    }
    public final ShotDebug debug=new ShotDebug();
    // 1.9：可調參數、假球過濾、嚴格出手判定。預設建構子 = 舊版行為（單元測試與舊回放沿用）。
    public final DetectionConfig cfg;
    public final BallFilter ballFilter;
    public final ShotGate gate;
    /** 本幀經過遮罩／靜止過濾後的偵測（給 ShotJudge 等下游使用）。 */
    public List<Detection> filtered=List.of();
    /** 球的追蹤編號：每次軌跡重新開始（追丟、瞬移、多球歧義）就 +1。 */
    public int trackId;
    public String gateEvent="";
    private HandRelease.Evidence lastHand;
    public AnalysisEngine(){this(DetectionConfig.legacy());}
    public AnalysisEngine(DetectionConfig cfg){this.cfg=cfg;ballFilter=new BallFilter(cfg);gate=new ShotGate(cfg);if(cfg.strictShots)debug.zone=cfg.makeZoneHalfWidthRims;}
    public final List<Shot> shots=new ArrayList<>();
    public final ArrayList<Point> trail=new ArrayList<>();
    public Arm arm; public Double elbow,forearm; public Shot release;
    public String state="正常偵測"; public int made;
    public String arcReason="等待球軌跡";
    private double lastArcEnd=-100;
    private boolean arcActive;
    private final HandRelease handRelease=new HandRelease();
    private double lastStrongBallTime=-100;
    private Detection lastStrongBall;
    public Detection trackedBall;
    private Detection hoop; private double hoopSeen=-100, lastShot=-100,lastMake=-100,lastSignal=-100,stateTime=-100;
    private Detection pendingHoop;
    private Detection rival;private double rivalSeen=-100;private int rivalHits;
    private double pendingHoopStart=-100,pendingHoopSeen=-100;
    private int pendingHoopHits,pendingHoopStrongHits,pendingHoopSupportedHits;
    private boolean latched,crossed,nearHand; private Point approach;
    private final ArrayList<Point> hoopPath=new ArrayList<>();
    private final ArrayDeque<PoseSample> history=new ArrayDeque<>();
    private double nearTime=-100; private float nearDistance;
    private int separationFrames;
    private final ArrayDeque<Point> weakBalls=new ArrayDeque<>();
    private final ArrayDeque<Double> weakSignals=new ArrayDeque<>();
    private record PoseSample(double t,Arm arm,double elbow,double forearm) {}
    public static Double elbowAngle(Arm arm){
        if(arm==null||!arm.valid())return null;
        double ax=arm.shoulder.x-arm.elbow.x,ay=arm.shoulder.y-arm.elbow.y;
        double bx=arm.wrist.x-arm.elbow.x,by=arm.wrist.y-arm.elbow.y;
        double den=Math.hypot(ax,ay)*Math.hypot(bx,by);
        return den<1e-6?null:Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,(ax*bx+ay*by)/den))));
    }
    public static Double forearmAngle(Arm arm){
        if(arm==null||!arm.valid()||Math.hypot(arm.wrist.x-arm.elbow.x,arm.wrist.y-arm.elbow.y)<1)return null;
        return Math.toDegrees(Math.atan2(arm.elbow.y-arm.wrist.y,Math.abs(arm.wrist.x-arm.elbow.x)));
    }
    /** 1.9：一大一小的重疊框（全畫面＋ROI、或模型同一顆球給兩個框）IoU 很低，但中心幾乎重合，是同一顆球。 */
    private static boolean sameBall(Detection a,Detection b){
        return Math.hypot(a.x()-b.x(),a.y()-b.y())<=.6*Math.max(Math.max(a.width(),a.height()),Math.max(b.width(),b.height()));
    }
    private Point lastTrackPoint;
    /** 速度上限（像素）；嚴格模式的防瞬移與「短暫歧義後是不是同一顆球」共用。 */
    private double jumpLimit(double dt,Detection selected,double diagonal,double t){
        Detection rim=recentHoop(t);double limit;
        if(rim!=null&&rim.width()>=4)limit=Math.min(cfg.maxBallSpeedRimsPerSec*rim.width()*dt,cfg.maxJumpRims*rim.width());
        else limit=Math.min(cfg.maxBallSpeedDiagPerSec*diagonal*dt,.3*diagonal);
        return Math.max(limit,2*Math.max(selected.width(),selected.height()));
    }
    private static double distance(Point a,Detection b){return Math.hypot(a.x-b.x(),a.y-b.y());}
    public Point updateBall(List<Detection> detections,double t,int width,int height){
        trackedBall=null;double diagonal=Math.hypot(width,height);
        if(!trail.isEmpty()&&t-trail.get(trail.size()-1).t>.65){trail.clear();handRelease.reset();nearHand=false;separationFrames=0;lastStrongBallTime=-100;lastStrongBall=null;}
        Point previous=trail.isEmpty()?null:trail.get(trail.size()-1);
        if(previous!=null&&t<=previous.t())return null;
        float predictedX=previous==null?0:previous.x(),predictedY=previous==null?0:previous.y();
        boolean moving=false;
        if(trail.size()>=2&&t-previous.t()<=.4){
            Point before=trail.get(trail.size()-2);double dt=previous.t()-before.t();
            if(dt>0&&dt<=.4){double vx=(previous.x()-before.x())/dt,vy=(previous.y()-before.y())/dt;
                moving=Math.hypot(vx,vy)>=diagonal*.04;
                double step=t-previous.t(),dx=vx*step,dy=vy*step,limit=diagonal*.3;
                double factor=Math.min(1,limit/Math.max(1,Math.hypot(dx,dy)));
                predictedX+=dx*factor;predictedY+=dy*factor;
            }
        }
        final float px=predictedX,py=predictedY;
        List<Detection> balls=new ArrayList<>();
        for(Detection d:detections)if(d.cls==0){
            boolean strong=d.confidence>=.15;
            boolean continuation=!strong&&d.confidence>=.08&&moving&&t-lastStrongBallTime<=.6
                &&Math.hypot(d.x()-px,d.y()-py)<=diagonal*(.025+Math.min(.1,(t-previous.t())*.35));
            // A high-confidence first ball has no velocity yet. One weaker rising observation
            // near an established rim may supply point two; it never starts a trail by itself.
            boolean secondPoint=!strong&&d.confidence>=.1&&trail.size()==1&&previous!=null
                &&lastStrongBall!=null&&lastStrongBall.confidence>=.3&&previous.t()==lastStrongBallTime
                &&t-previous.t()<=.45&&hoop!=null&&t-hoopSeen<=1
                &&Math.abs(previous.x()-hoop.x())<=2*hoop.width()&&Math.abs(d.x()-hoop.x())<=2*hoop.width()
                &&previous.y()>=hoop.y1()-2*hoop.height()&&previous.y()<=hoop.y2()+hoop.height()
                &&d.y()>=hoop.y1()-4*hoop.height()&&d.y()<=hoop.y2()+hoop.height()
                &&previous.y()-d.y()>=Math.max(4,.12*hoop.height())
                &&d.width()>=.5*lastStrongBall.width()&&d.width()<=1.8*lastStrongBall.width()
                &&d.height()>=.4*lastStrongBall.height()&&d.height()<=2*lastStrongBall.height()
                &&Math.hypot(d.x()-px,d.y()-py)<=diagonal*(.025+Math.min(.1,(t-previous.t())*.35));
            if(!strong&&!continuation&&!secondPoint)continue;
            boolean duplicate=false;for(Detection b:balls)if(YoloDecoder.iou(b,d)>.25||cfg.strictShots&&sameBall(b,d)){duplicate=true;break;}if(!duplicate)balls.add(d);
        }
        if(balls.isEmpty())return null;
        Detection selected;
        if(trail.isEmpty()){
            // Do not choose an arbitrary identity when several balls are visible.
            if(balls.size()!=1)return null;selected=balls.get(0);
        }else{
            java.util.function.ToDoubleFunction<Detection> score=b->Math.hypot(b.x()-px,b.y()-py)+Math.max(0,.15-b.confidence)*diagonal*.2;
            balls.sort(Comparator.comparingDouble(score));
            double gate=Math.hypot(width,height)*(.06+Math.min(.2,(t-previous.t)*1.2));
            if(Math.hypot(balls.get(0).x()-px,balls.get(0).y()-py)>gate)return null;
            if(balls.size()>1&&score.applyAsDouble(balls.get(1))-score.applyAsDouble(balls.get(0))<Math.max(10,balls.get(0).width())){trail.clear();handRelease.reset();nearHand=false;return null;}
            selected=balls.get(0);
        }
        if(previous!=null&&!trail.isEmpty()&&cfg.strictShots){
            // 1.9 防瞬移：相鄰觀測的位移超過物理上限 → 不是同一顆球，切斷軌跡重新開始。
            double dt=Math.max(1e-3,t-previous.t()),jump=Math.hypot(selected.x()-previous.x(),selected.y()-previous.y());
            double limit=jumpLimit(dt,selected,diagonal,t);
            if(jump>limit){
                trail.clear();lastTrackPoint=null;handRelease.reset();nearHand=false;separationFrames=0;lastStrongBallTime=-100;lastStrongBall=null;
                gateEvent=String.format(Locale.US,"瞬移 %.0fpx > 上限 %.0fpx，視為不同顆球",jump,limit);
                if(balls.size()!=1)return null;
            }
        }
        trackedBall=selected;if(selected.confidence>=.15){lastStrongBallTime=t;lastStrongBall=selected;}
        if(trail.isEmpty()){
            // 嚴格模式：只因短暫歧義／漏一兩幀而清空的軌跡，若新點與上一點在速度上限內，仍是同一顆球（同一個編號）。
            Point last=lastTrackPoint;
            boolean same=cfg.strictShots&&last!=null&&t-last.t()<=cfg.maxGapSeconds
                &&Math.hypot(selected.x()-last.x(),selected.y()-last.y())<=jumpLimit(Math.max(1e-3,t-last.t()),selected,diagonal,t);
            if(!same)trackId++;
        }
        Point point=new Point(t,selected.x(),selected.y());trail.add(point);lastTrackPoint=point;
        trail.removeIf(p->t-p.t>1.5);return point;
    }
    public void update(List<Detection> detections,Arm selectedArm,double t,int width,int height){
        update(detections,selectedArm,t,width,height,true);
    }
    public void update(List<Detection> detections,Arm selectedArm,double t,int width,int height,boolean fullViewHoop){
        if(t<lastShot){reset();}
        detections=ballFilter.apply(detections,t,width,height,recentHoop(t));filtered=detections;
        if(fullViewHoop)observeShooter(detections,t);
        if(arm!=null&&selectedArm!=null&&Math.hypot(arm.shoulder.x-selectedArm.shoulder.x,arm.shoulder.y-selectedArm.shoulder.y)>Math.max(60,Math.hypot(arm.elbow.x-arm.wrist.x,arm.elbow.y-arm.wrist.y)*2)){
            history.clear();handRelease.reset();nearHand=false;separationFrames=0;elbow=forearm=null;
        }
        arm=selectedArm; Double rawElbow=elbowAngle(arm),rawForearm=forearmAngle(arm);
        if(rawElbow!=null&&rawForearm!=null){
            elbow=elbow==null?rawElbow:.6*elbow+.4*rawElbow;
            forearm=forearm==null?rawForearm:.6*forearm+.4*rawForearm;
            history.add(new PoseSample(t,arm,rawElbow,rawForearm));
        }else{elbow=forearm=null;nearHand=false;separationFrames=0;}
        while(!history.isEmpty()&&t-history.peek().t>.5)history.remove();
        if(!trail.isEmpty()&&t-trail.get(trail.size()-1).t>.65)arcActive=false;
        Point ball=updateBall(detections,t,width,height);
        if(fullViewHoop||debug.above==null||!debug.result.equals("PENDING"))updateHoop(detections,t);
        else if(hoop!=null){
            // The crop still observes the rim: refresh its lifetime without moving the scoring lines
            // during an active crossing. Ignoring all crop observations incorrectly expired it.
            for(Detection d:detections)if(d.cls==3&&d.confidence>=.15&&YoloDecoder.iou(d,hoop)>=.4
                &&Math.abs(d.x()-hoop.x())<=.5*hoop.width()&&Math.abs(d.y()-hoop.y())<=.5*hoop.height()){
                hoopSeen=t;break;
            }
        }
        HandRelease.Evidence hand=handRelease.update(ball,trackedBall,arm,recentHoop(t),t);
        if(hand!=null&&cfg.strictShots){lastHand=hand;}
        else if(hand!=null){
            Shot shot=null;
            if(arcActive&&!shots.isEmpty()&&t-lastShot<=1.5)shot=shots.get(shots.size()-1);
            else if(t-lastShot>=1.5){shot=newShot(t,"HAND_RELEASE");arcActive=true;lastArcEnd=t;}
            if(shot!=null&&shot.releaseTime==null){
                shot.releaseTime=hand.heldAt();shot.confirmedAt=hand.confirmedAt();
                shot.releaseMethod="LAST_HELD_BEFORE_OBSERVED_SEPARATION";
                shot.elbow=elbowAngle(hand.heldArm());shot.forearm=forearmAngle(hand.heldArm());release=shot;
            }
        }
        if(ball!=null){
            BallArc.Assessment assessment=BallArc.assess(trail,hoop!=null&&t-hoopSeen<=1?hoop:null,width,height);
            arcReason=assessment.reason();
            BallArc.Evidence arc=assessment.evidence();
            if(arc!=null&&arcActive&&!shots.isEmpty()){
                Shot current=shots.get(shots.size()-1);
                // A fourth observed point may establish the full parabola for an already counted
                // short approach. Upgrade its evidence without counting the same flight again.
                if((current.source.equals("SHORT_HOOP_APPROACH")||current.source.equals("HAND_RELEASE"))&&t-current.time<=1.2&&arc.firstTime()<=current.time){
                    if(!current.source.equals("HAND_RELEASE"))current.source="BALL_ARC";current.trajectory=arc.angle();
                }
            }
            if(cfg.strictShots){
                // 嚴格模式：拋物線擬合只用來顯示原因與角度，出手由 ShotGate 決定。
                if(arc!=null&&!shots.isEmpty()&&t-shots.get(shots.size()-1).time<=2&&shots.get(shots.size()-1).trajectory==null)shots.get(shots.size()-1).trajectory=arc.angle();
            }
            else if(arc!=null&&!arcActive&&t-lastShot>=1.5&&arc.firstTime()>lastArcEnd){
                Shot shot=newShot(t,"BALL_ARC");shot.trajectory=arc.angle();
                lastArcEnd=t;arcActive=true;
            }
            Point descending=DescendingShot.evidence(trail,recentHoop(t));
            Point shortApproach=BallArc.shortApproach(trail,recentHoop(t));
            if(!cfg.strictShots&&shortApproach!=null&&!arcActive&&t-lastShot>=2.5&&shortApproach.t()>lastArcEnd){
                newShot(t,"SHORT_HOOP_APPROACH");lastArcEnd=t;arcActive=true;
            }
            if(!cfg.strictShots&&descending!=null&&!arcActive&&t-lastShot>=2.5&&descending.t()>lastArcEnd){
                newShot(t,"ABOVE_HOOP_DESCENDING");lastArcEnd=t;arcActive=true;
            }
            if(cfg.strictShots)arcReason="嚴格判定："+gate.progress()+"｜"+gate.reason;
            else if(arcActive)arcReason=!shots.isEmpty()&&shots.get(shots.size()-1).source.equals("HAND_RELEASE")?"已確認抬球離手出手，持續追蹤":!shots.isEmpty()&&shots.get(shots.size()-1).source.equals("ABOVE_HOOP_DESCENDING")?"已確認框上下降投籃；出手角度無法確認":!shots.isEmpty()&&shots.get(shots.size()-1).source.equals("SHORT_HOOP_APPROACH")?"已確認近框短球路；出手角度無法確認":"已確認本次拋物線出手，持續追蹤";
        }else{boolean seen=false;for(Detection d:detections)if(d.cls()==0&&d.confidence()>=.15)seen=true;arcReason=seen?"球位置跳動／多球歧義，無法連續追蹤":"未偵測到球；請讓球與籃框清楚入鏡";}
        if(arcActive&&ball!=null)lastArcEnd=t;
        if(arcActive&&ball!=null&&hoop!=null&&ball.y()>hoop.y2()&&t-lastShot>.8)arcActive=false;
        if(ball==null&&!trail.isEmpty()&&t-trail.get(trail.size()-1).t>.65)arcActive=false;
        scoreTrajectory(detections,t);
        if(t-stateTime>3){boolean unresolved=!shots.isEmpty()&&shots.get(shots.size()-1).outcome.equals("無法判定");state=open(t)&&unresolved?"疑似投籃，等待判定":unresolved?"無法判定":"正常偵測";}
    }
    private Shot newShot(double t,String source){Shot s=new Shot(shots.size()+1,t,source);shots.add(s);lastShot=t;state="疑似投籃，等待判定";stateTime=t;hoopPath.clear();approach=null;crossed=false;return s;}
    private boolean open(double t){return !shots.isEmpty()&&!shots.get(shots.size()-1).outcome.equals("確認進球")&&t-lastShot<=5;}
    private void updateHoop(List<Detection> detections,double t){
        Detection best=null,proposal=null;for(Detection d:detections)if(d.cls==3){
            boolean matches=hoop!=null&&t-hoopSeen<1&&d.confidence>=.08
                &&Math.abs(d.x()-hoop.x())<=.5*hoop.width()
                &&Math.abs(d.y()-hoop.y())<=.5*hoop.height()&&YoloDecoder.iou(d,hoop)>=.4;
            // Lower confidence may refresh a recent spatially corroborated hoop, never seed one.
            if(d.confidence<.5&&!matches){if(d.confidence>=.08&&(proposal==null||d.confidence>proposal.confidence))proposal=d;continue;}
            if(hoop!=null&&t-hoopSeen<1&&(Math.abs(d.x()-hoop.x())>=hoop.width()||Math.abs(d.y()-hoop.y())>=hoop.width())){
                // 1.12：鎖錯籃框（遠距離時先被低信心的雜物鎖住）。別處反覆出現明顯更像籃框的框（2 秒內 3 次），就換過去。
                if(cfg.strictShots&&d.confidence>=.5&&d.confidence>=hoop.confidence+.2){
                    boolean same=rival!=null&&t-rivalSeen<=2&&Math.abs(d.x()-rival.x())<=rival.width()&&Math.abs(d.y()-rival.y())<=rival.width();
                    rivalHits=same?rivalHits+1:1;rival=d;rivalSeen=t;
                    if(rivalHits>=3){hoop=d;hoopSeen=t;hoopPath.clear();approach=null;crossed=false;rival=null;rivalHits=0;gateEvent="改鎖定另一個更像籃框的位置";return;}
                }
                continue;
            }
            if(best==null||d.width()*d.height()*d.confidence>best.width()*best.height()*best.confidence)best=d;
        }
        if(best!=null){
            if(hoop==null||t-hoopSeen>=1){hoop=best;hoopPath.clear();approach=null;crossed=false;}
            else hoop=new Detection(3,best.confidence,.8f*hoop.x1+.2f*best.x1,.8f*hoop.y1+.2f*best.y1,.8f*hoop.x2+.2f*best.x2,.8f*hoop.y2+.2f*best.y2);
            hoopSeen=t;
            pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=pendingHoopSupportedHits=0;
        }else if(proposal!=null){
            boolean agrees=pendingHoop!=null&&t-pendingHoopSeen<=.5&&YoloDecoder.iou(proposal,pendingHoop)>=.5
                &&Math.abs(proposal.x()-pendingHoop.x())<=.3*pendingHoop.width()
                &&Math.abs(proposal.y()-pendingHoop.y())<=.3*pendingHoop.height();
            if(!agrees){pendingHoop=proposal;pendingHoopHits=1;pendingHoopStrongHits=proposal.confidence>=.2?1:0;pendingHoopSupportedHits=proposal.confidence>=.15?1:0;pendingHoopStart=t;}
            else{pendingHoop=new Detection(3,proposal.confidence,.7f*pendingHoop.x1+.3f*proposal.x1,.7f*pendingHoop.y1+.3f*proposal.y1,.7f*pendingHoop.x2+.3f*proposal.x2,.7f*pendingHoop.y2+.3f*proposal.y2);pendingHoopHits++;if(proposal.confidence>=.2)pendingHoopStrongHits++;if(proposal.confidence>=.15)pendingHoopSupportedHits++;}
            pendingHoopSeen=t;
            // Reacquire a recently confirmed rim from two corroborating observations. A new or
            // shifted rim still needs the normal longer consensus; stale geometry alone is never fresh.
            boolean reacquired=hoop!=null&&t-hoopSeen>=1&&t-hoopSeen<=3
                &&pendingHoopSupportedHits>=2&&t-pendingHoopStart>=.1
                &&YoloDecoder.iou(pendingHoop,hoop)>=.5
                &&Math.abs(pendingHoop.x()-hoop.x())<=.3*hoop.width()
                &&Math.abs(pendingHoop.y()-hoop.y())<=.3*hoop.height();
            if((pendingHoopStrongHits>=4&&t-pendingHoopStart>=.25)||(pendingHoopSupportedHits>=6&&t-pendingHoopStart>=.4)
                ||(pendingHoopHits>=8&&pendingHoopSupportedHits>=2&&t-pendingHoopStart>=1)||reacquired){
                hoop=pendingHoop;hoopSeen=t;pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=pendingHoopSupportedHits=0;
            }
        }
    }
    /** 1.11：尚未確認、但最近一秒內看到的籃框候選（給找籃框時鎖定同一塊區域）。 */
    public Detection hoopCandidate(double t){return pendingHoop!=null&&t-pendingHoopSeen<=1?pendingHoop:null;}
    /** 1.11：曾經確認過的籃框（跟丟後 maxAge 秒內回原位找）。 */
    public Detection lastHoop(double t,double maxAge){return hoop!=null&&t-hoopSeen<=maxAge?hoop:null;}
    private Detection shooter;private double shooterSeen=-100;
    /** 1.12：最近一秒內整張畫面看到的投籃者（或唯一／最大的球員）框。 */
    public Detection shooterBox(double t){return shooter!=null&&t-shooterSeen<=1?shooter:null;}
    private void observeShooter(List<Detection> detections,double t){
        Detection best=null;
        for(Detection d:detections)if(d.cls==4&&d.confidence>=.25&&(best==null||best.cls!=4||d.confidence>best.confidence))best=d;
        if(best==null)for(Detection d:detections)if(d.cls==2&&d.confidence>=.3&&(best==null||d.height()>best.height()))best=d;
        if(best!=null){shooter=best;shooterSeen=t;}
    }
    public Detection recentHoop(double t){return hoop!=null&&t>=hoopSeen&&t-hoopSeen<=1?hoop:null;}
    private void scoreTrajectory(List<Detection> detections,double t){
        if(cfg.strictShots){scoreStrict(detections,t);return;}
        if(debug.update(detections,hoop,t,hoop!=null&&t-hoopSeen<=1,trackedBall)&&t-lastMake>=.5){
            if(!open(t))newShot(t,"確認穿框補記出手");
            Shot shot=shots.get(shots.size()-1);
            if(!shot.outcome.equals("確認進球")){shot.outcome="確認進球";made++;lastMake=t;state=shot.outcome;stateTime=t;latched=true;lastSignal=t;}
        }else if(debug.result.equals("MISS")&&open(t)){
            Shot shot=shots.get(shots.size()-1);shot.outcome="確認未進";state=shot.outcome;stateTime=t;
        }
    }
    private void scoreStrict(List<Detection> detections,double t){
        boolean netMade=debug.update(detections,hoop,t,hoop!=null&&t-hoopSeen<=1,trackedBall)&&t-lastMake>=.5;
        Point ball=trackedBall==null||trail.isEmpty()?null:trail.get(trail.size()-1);
        if(ball!=null&&ball.t()!=t)ball=null;
        ShotGate.Confirmed confirmed=gate.update(t,trackId,ball,recentHoop(t),arm,netMade);
        if(confirmed!=null){
            Shot shot=newShot(t,"STRICT_ARC");shot.time=confirmed.releaseTime();
            HandRelease.Evidence hand=lastHand;
            if(hand!=null&&hand.heldAt()>=confirmed.releaseTime()-1&&hand.heldAt()<=confirmed.releaseTime()+.5){
                shot.releaseTime=hand.heldAt();shot.confirmedAt=hand.confirmedAt();shot.releaseMethod="LAST_HELD_BEFORE_OBSERVED_SEPARATION";
                shot.elbow=elbowAngle(hand.heldArm());shot.forearm=forearmAngle(hand.heldArm());release=shot;lastHand=null;
            }
            gateEvent=confirmed.how();
        }
        if(netMade){
            if(open(t)){
                Shot shot=shots.get(shots.size()-1);
                if(!shot.outcome.equals("確認進球")){shot.outcome="確認進球";made++;lastMake=t;state=shot.outcome;stateTime=t;latched=true;lastSignal=t;}
            }else gateEvent="穿框訊號但沒有完整出手軌跡，不計（可能是假球或運球）";
        }else if(debug.result.equals("MISS")&&open(t)){
            Shot shot=shots.get(shots.size()-1);if(shot.outcome.equals("無法判定")){shot.outcome="確認未進";state=shot.outcome;stateTime=t;}
        }
    }
    public void reset(){lastTrackPoint=null;gate.reset();ballFilter.reset();lastHand=null;filtered=List.of();handRelease.reset();lastStrongBall=null;lastArcEnd=lastStrongBallTime=-100;trackedBall=null;arcActive=false;debug.reset();shots.clear();trail.clear();history.clear();hoopPath.clear();made=0;arm=null;elbow=forearm=null;release=null;hoop=pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=pendingHoopSupportedHits=0;pendingHoopStart=pendingHoopSeen=-100;approach=null;crossed=nearHand=latched=false;lastShot=lastMake=lastSignal=hoopSeen=stateTime=nearTime=-100;state="正常偵測";separationFrames=0;}
    public void clearTemporal(){lastTrackPoint=null;gate.reset();ballFilter.reset();lastHand=null;handRelease.reset();lastStrongBall=null;lastArcEnd=lastStrongBallTime=-100;trackedBall=null;arcActive=false;debug.reset();trail.clear();history.clear();hoopPath.clear();weakBalls.clear();weakSignals.clear();arm=null;elbow=forearm=null;release=null;hoop=pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=pendingHoopSupportedHits=0;pendingHoopStart=pendingHoopSeen=-100;approach=null;crossed=nearHand=false;hoopSeen=nearTime=-100;separationFrames=0;}
}

