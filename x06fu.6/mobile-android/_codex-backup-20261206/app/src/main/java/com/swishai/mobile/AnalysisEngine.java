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
            boolean duplicate=false;for(Detection b:balls)if(YoloDecoder.iou(b,d)>.25){duplicate=true;break;}if(!duplicate)balls.add(d);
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
        trackedBall=selected;if(selected.confidence>=.15){lastStrongBallTime=t;lastStrongBall=selected;}
        Point point=new Point(t,selected.x(),selected.y());trail.add(point);
        trail.removeIf(p->t-p.t>1.5);return point;
    }
    public void update(List<Detection> detections,Arm selectedArm,double t,int width,int height){
        update(detections,selectedArm,t,width,height,true);
    }
    public void update(List<Detection> detections,Arm selectedArm,double t,int width,int height,boolean fullViewHoop){
        if(t<lastShot){reset();}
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
        if(hand!=null){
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
            if(arc!=null&&!arcActive&&t-lastShot>=1.5&&arc.firstTime()>lastArcEnd){
                Shot shot=newShot(t,"BALL_ARC");shot.trajectory=arc.angle();
                lastArcEnd=t;arcActive=true;
            }
            Point descending=DescendingShot.evidence(trail,recentHoop(t));
            Point shortApproach=BallArc.shortApproach(trail,recentHoop(t));
            if(shortApproach!=null&&!arcActive&&t-lastShot>=2.5&&shortApproach.t()>lastArcEnd){
                newShot(t,"SHORT_HOOP_APPROACH");lastArcEnd=t;arcActive=true;
            }
            if(descending!=null&&!arcActive&&t-lastShot>=2.5&&descending.t()>lastArcEnd){
                newShot(t,"ABOVE_HOOP_DESCENDING");lastArcEnd=t;arcActive=true;
            }
            if(arcActive)arcReason=!shots.isEmpty()&&shots.get(shots.size()-1).source.equals("HAND_RELEASE")?"已確認抬球離手出手，持續追蹤":!shots.isEmpty()&&shots.get(shots.size()-1).source.equals("ABOVE_HOOP_DESCENDING")?"已確認框上下降投籃；出手角度無法確認":!shots.isEmpty()&&shots.get(shots.size()-1).source.equals("SHORT_HOOP_APPROACH")?"已確認近框短球路；出手角度無法確認":"已確認本次拋物線出手，持續追蹤";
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
            if(hoop!=null&&t-hoopSeen<1&&(Math.abs(d.x()-hoop.x())>=hoop.width()||Math.abs(d.y()-hoop.y())>=hoop.width()))continue;
            if(best==null||d.width()*d.height()*d.confidence>best.width()*best.height()*best.confidence)best=d;
        }
        if(best!=null){
            if(hoop==null||t-hoopSeen>=1){hoop=best;hoopPath.clear();approach=null;crossed=false;}
            else hoop=new Detection(3,best.confidence,.8f*hoop.x1+.2f*best.x1,.8f*hoop.y1+.2f*best.y1,.8f*hoop.x2+.2f*best.x2,.8f*hoop.y2+.2f*best.y2);
            hoopSeen=t;
            pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=pendingHoopSupportedHits=0;
        }else if(proposal!=null){
            // A full scan and alternating search crops can exceed 0.5 s on a slow device.
            boolean agrees=pendingHoop!=null&&t-pendingHoopSeen<=1.25&&YoloDecoder.iou(proposal,pendingHoop)>=.5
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
    public Detection recentHoop(double t){return hoop!=null&&t>=hoopSeen&&t-hoopSeen<=1?hoop:null;}
    private void scoreTrajectory(List<Detection> detections,double t){
        if(debug.update(detections,hoop,t,hoop!=null&&t-hoopSeen<=1,trackedBall)&&t-lastMake>=.5){
            if(!open(t))newShot(t,"確認穿框補記出手");
            Shot shot=shots.get(shots.size()-1);
            if(!shot.outcome.equals("確認進球")){shot.outcome="確認進球";made++;lastMake=t;state=shot.outcome;stateTime=t;latched=true;lastSignal=t;}
        }else if(debug.result.equals("MISS")&&open(t)){
            Shot shot=shots.get(shots.size()-1);shot.outcome="確認未進";state=shot.outcome;stateTime=t;
        }
    }
    public void reset(){handRelease.reset();lastStrongBall=null;lastArcEnd=lastStrongBallTime=-100;trackedBall=null;arcActive=false;debug.reset();shots.clear();trail.clear();history.clear();hoopPath.clear();made=0;arm=null;elbow=forearm=null;release=null;hoop=pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=pendingHoopSupportedHits=0;pendingHoopStart=pendingHoopSeen=-100;approach=null;crossed=nearHand=latched=false;lastShot=lastMake=lastSignal=hoopSeen=stateTime=nearTime=-100;state="正常偵測";separationFrames=0;}
    public void clearTemporal(){handRelease.reset();lastStrongBall=null;lastArcEnd=lastStrongBallTime=-100;trackedBall=null;arcActive=false;debug.reset();trail.clear();history.clear();hoopPath.clear();weakBalls.clear();weakSignals.clear();arm=null;elbow=forearm=null;release=null;hoop=pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=pendingHoopSupportedHits=0;pendingHoopStart=pendingHoopSeen=-100;approach=null;crossed=nearHand=false;hoopSeen=nearTime=-100;separationFrames=0;}
}

