package com.swishai.mobile;

import java.util.*;
import com.swishai.mobile.AnalysisEngine.Joint;

/**
 * Per-shot body measurements from MediaPipe Pose (33 landmarks, image pixels, 2D only).
 * Release = the highest wrist of the shooting arm in the 2.2 s before the shot was counted;
 * dip = the deepest knee bend in the 1.5 s before release. A joint below 0.5 confidence is
 * never guessed: that measurement is null and the report shows 無法確認.
 */
public final class ShotPose {
    public record Metrics(Double knee,Double dipToRelease,Double elbow,Double forearm,Double height) {
        public static final Metrics NONE=new Metrics(null,null,null,null,null);
        public boolean empty(){return knee==null&&dipToRelease==null&&elbow==null&&forearm==null&&height==null;}
    }
    private record Sample(double t,List<Joint> joints) {}
    private static final int NOSE=0,L_SHOULDER=11,R_SHOULDER=12,L_ELBOW=13,R_ELBOW=14,L_WRIST=15,R_WRIST=16,
        L_HIP=23,R_HIP=24,L_KNEE=25,R_KNEE=26,L_ANKLE=27,R_ANKLE=28;
    static final float MIN_CONFIDENCE=.5f;
    private final ArrayDeque<Sample> samples=new ArrayDeque<>();

    public synchronized void add(double t,List<Joint> pose){
        if(pose==null||pose.size()<33||!Double.isFinite(t))return;
        if(!samples.isEmpty()&&t<=samples.peekLast().t())samples.clear(); // a new round restarts the clock
        samples.add(new Sample(t,List.copyOf(pose)));
        while(!samples.isEmpty()&&t-samples.peekFirst().t()>8)samples.removeFirst();
    }
    public synchronized void clear(){samples.clear();}

    public synchronized Metrics measure(double shotTime){
        List<Sample> window=new ArrayList<>();
        for(Sample s:samples)if(s.t()>=shotTime-2.2&&s.t()<=shotTime+.3)window.add(s);
        if(window.isEmpty())return Metrics.NONE;
        Sample release=null;int side=-1;double best=Double.MAX_VALUE;
        for(Sample s:window)for(int k=0;k<2;k++){
            Joint w=s.joints().get(k==0?L_WRIST:R_WRIST),sh=s.joints().get(k==0?L_SHOULDER:R_SHOULDER);
            if(!ok(w)||!ok(sh)||w.y()>sh.y())continue; // a release has the wrist above the shoulder
            if(w.y()<best){best=w.y();release=s;side=k;}
        }
        if(release==null)return new Metrics(deepestKnee(window,Double.NEGATIVE_INFINITY,shotTime),null,null,null,null);
        List<Joint> j=release.joints();
        Joint shoulder=j.get(side==0?L_SHOULDER:R_SHOULDER),elbow=j.get(side==0?L_ELBOW:R_ELBOW),wrist=j.get(side==0?L_WRIST:R_WRIST);
        Double elbowAngle=ok(elbow)?angle(shoulder,elbow,wrist):null;
        Double forearm=ok(elbow)&&Math.hypot(wrist.x()-elbow.x(),wrist.y()-elbow.y())>=1
            ?Math.toDegrees(Math.atan2(elbow.y()-wrist.y(),Math.abs(wrist.x()-elbow.x()))):null;
        Double height=null;Joint nose=j.get(NOSE),ls=j.get(L_SHOULDER),rs=j.get(R_SHOULDER);
        if(ok(nose)&&ok(ls)&&ok(rs)){double mid=(ls.y()+rs.y())/2,head=mid-nose.y();if(head>2)height=(shoulder.y()-wrist.y())/head;}
        double[] dip=deepestKneeWithTime(window,release.t()-1.5,release.t());
        Double knee=dip==null?null:dip[0];
        Double rise=dip==null||release.t()-dip[1]<.05?null:release.t()-dip[1];
        return new Metrics(knee,rise,elbowAngle,forearm,height);
    }
    private static Double deepestKnee(List<Sample> window,double from,double to){double[] d=deepestKneeWithTime(window,from,to);return d==null?null:d[0];}
    private static double[] deepestKneeWithTime(List<Sample> window,double from,double to){
        double[] best=null;
        for(Sample s:window){if(s.t()<from||s.t()>to)continue;
            for(int k=0;k<2;k++){Joint hip=s.joints().get(k==0?L_HIP:R_HIP),knee=s.joints().get(k==0?L_KNEE:R_KNEE),ankle=s.joints().get(k==0?L_ANKLE:R_ANKLE);
                if(!ok(hip)||!ok(knee)||!ok(ankle))continue;Double a=angle(hip,knee,ankle);
                if(a!=null&&(best==null||a<best[0]))best=new double[]{a,s.t()};}
        }
        return best;
    }
    static boolean ok(Joint j){return j!=null&&j.confidence()>=MIN_CONFIDENCE&&Float.isFinite(j.x())&&Float.isFinite(j.y());}
    static Double angle(Joint a,Joint b,Joint c){
        double ax=a.x()-b.x(),ay=a.y()-b.y(),cx=c.x()-b.x(),cy=c.y()-b.y(),den=Math.hypot(ax,ay)*Math.hypot(cx,cy);
        return den<1e-6?null:Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,(ax*cx+ay*cy)/den))));
    }
}
