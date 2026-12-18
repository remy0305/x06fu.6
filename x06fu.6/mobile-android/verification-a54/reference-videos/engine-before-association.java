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
    private Detection hoop; private double hoopSeen=-100, lastShot=-100,lastMake=-100,lastSignal=-100,stateTime=-100;
    private Detection pendingHoop;
    private double pendingHoopStart=-100,pendingHoopSeen=-100;
    private int pendingHoopHits,pendingHoopStrongHits;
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
        List<Detection> balls=new ArrayList<>(); for(Detection d:detections)if(d.cls==0&&d.confidence>=.15){boolean duplicate=false;for(Detection b:balls)if(YoloDecoder.iou(b,d)>.25){duplicate=true;break;}if(!duplicate)balls.add(d);}
        if(!trail.isEmpty()&&t-trail.get(trail.size()-1).t>.65){trail.clear();nearHand=false;separationFrames=0;}
        if(balls.isEmpty())return null;
        Detection selected;
        if(trail.isEmpty()){
            // Do not choose an arbitrary identity when several balls are visible.
            if(balls.size()!=1)return null;selected=balls.get(0);
        }else{
            Point previous=trail.get(trail.size()-1);
            balls.sort(Comparator.comparingDouble(b->distance(previous,b)));
            double gate=Math.hypot(width,height)*(.06+Math.min(.2,(t-previous.t)*1.2));
            if(distance(previous,balls.get(0))>gate)return null;
            if(balls.size()>1&&distance(previous,balls.get(1))-distance(previous,balls.get(0))<Math.max(10,balls.get(0).width())){trail.clear();nearHand=false;return null;}
            selected=balls.get(0);
        }
        Point point=new Point(t,selected.x(),selected.y());trail.add(point);
        trail.removeIf(p->t-p.t>1.5);return point;
    }
    public void update(List<Detection> detections,Arm selectedArm,double t,int width,int height){
        if(t<lastShot){reset();}
        if(arm!=null&&selectedArm!=null&&Math.hypot(arm.shoulder.x-selectedArm.shoulder.x,arm.shoulder.y-selectedArm.shoulder.y)>Math.max(60,Math.hypot(arm.elbow.x-arm.wrist.x,arm.elbow.y-arm.wrist.y)*2)){
            history.clear();nearHand=false;separationFrames=0;elbow=forearm=null;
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
        updateHoop(detections,t);
        if(ball!=null){
            BallArc.Assessment assessment=BallArc.assess(trail,hoop!=null&&t-hoopSeen<=1?hoop:null,width,height);
            arcReason=assessment.reason();
            BallArc.Evidence arc=assessment.evidence();
            if(arc!=null&&!arcActive&&t-lastShot>=1.5&&arc.firstTime()>lastArcEnd){
                Shot shot=newShot(t,"BALL_ARC");shot.trajectory=arc.angle();
                lastArcEnd=t;arcActive=true;
            }
            if(arcActive)arcReason="已確認本次拋物線出手，持續追蹤";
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
            boolean matches=hoop!=null&&t-hoopSeen<1&&d.confidence>=.15
                &&Math.abs(d.x()-hoop.x())<=.5*hoop.width()
                &&Math.abs(d.y()-hoop.y())<=.5*hoop.height()&&YoloDecoder.iou(d,hoop)>=.4;
            // Lower confidence may refresh a recent spatially corroborated hoop, never seed one.
            if(d.confidence<.5&&!matches){if(d.confidence>=.15&&(proposal==null||d.confidence>proposal.confidence))proposal=d;continue;}
            if(hoop!=null&&t-hoopSeen<1&&(Math.abs(d.x()-hoop.x())>=hoop.width()||Math.abs(d.y()-hoop.y())>=hoop.width()))continue;
            if(best==null||d.width()*d.height()*d.confidence>best.width()*best.height()*best.confidence)best=d;
        }
        if(best!=null){
            if(hoop==null||t-hoopSeen>=1){hoop=best;hoopPath.clear();approach=null;crossed=false;}
            else hoop=new Detection(3,best.confidence,.8f*hoop.x1+.2f*best.x1,.8f*hoop.y1+.2f*best.y1,.8f*hoop.x2+.2f*best.x2,.8f*hoop.y2+.2f*best.y2);
            hoopSeen=t;
            pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=0;
        }else if(proposal!=null){
            boolean agrees=pendingHoop!=null&&t-pendingHoopSeen<=.5&&YoloDecoder.iou(proposal,pendingHoop)>=.5
                &&Math.abs(proposal.x()-pendingHoop.x())<=.3*pendingHoop.width()
                &&Math.abs(proposal.y()-pendingHoop.y())<=.3*pendingHoop.height();
            if(!agrees){pendingHoop=proposal;pendingHoopHits=1;pendingHoopStrongHits=proposal.confidence>=.2?1:0;pendingHoopStart=t;}
            else{pendingHoop=new Detection(3,proposal.confidence,.7f*pendingHoop.x1+.3f*proposal.x1,.7f*pendingHoop.y1+.3f*proposal.y1,.7f*pendingHoop.x2+.3f*proposal.x2,.7f*pendingHoop.y2+.3f*proposal.y2);pendingHoopHits++;if(proposal.confidence>=.2)pendingHoopStrongHits++;}
            pendingHoopSeen=t;
            if((pendingHoopStrongHits>=4&&t-pendingHoopStart>=.25)||(pendingHoopHits>=6&&t-pendingHoopStart>=.4)){hoop=pendingHoop;hoopSeen=t;pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=0;}
        }
    }
    public Detection recentHoop(double t){return hoop!=null&&t>=hoopSeen&&t-hoopSeen<=1?hoop:null;}
    private void scoreTrajectory(List<Detection> detections,double t){
        if(debug.update(detections,hoop,t,hoop!=null&&t-hoopSeen<=1)&&t-lastMake>=.5){
            if(!open(t))newShot(t,"確認穿框補記出手");
            Shot shot=shots.get(shots.size()-1);
            if(!shot.outcome.equals("確認進球")){shot.outcome="確認進球";made++;lastMake=t;state=shot.outcome;stateTime=t;latched=true;lastSignal=t;}
        }else if(debug.result.equals("MISS")&&open(t)){
            Shot shot=shots.get(shots.size()-1);shot.outcome="確認未進";state=shot.outcome;stateTime=t;
        }
    }
    public void reset(){lastArcEnd=-100;arcActive=false;debug.reset();shots.clear();trail.clear();history.clear();hoopPath.clear();made=0;arm=null;elbow=forearm=null;release=null;hoop=pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=0;pendingHoopStart=pendingHoopSeen=-100;approach=null;crossed=nearHand=latched=false;lastShot=lastMake=lastSignal=hoopSeen=stateTime=nearTime=-100;state="正常偵測";separationFrames=0;}
    public void clearTemporal(){lastArcEnd=-100;arcActive=false;debug.reset();trail.clear();history.clear();hoopPath.clear();weakBalls.clear();weakSignals.clear();arm=null;elbow=forearm=null;release=null;hoop=pendingHoop=null;pendingHoopHits=pendingHoopStrongHits=0;pendingHoopStart=pendingHoopSeen=-100;approach=null;crossed=nearHand=false;hoopSeen=nearTime=-100;separationFrames=0;}
}
