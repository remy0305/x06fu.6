package com.swishai.mobile;

import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/** Fits x(t) linearly and y(t) quadratically; image y increases downward. */
public final class BallArc {
    private static final int MIN_POINTS=4;
    private static final double MIN_SPAN=.16;
    public record Evidence(double firstTime,double angle,double error) {}
    public record Assessment(Evidence evidence,String reason) {}
    /** Three real near-rim observations; no inferred release time or angle. */
    public static Point shortApproach(List<Point> trail,Detection hoop){
        if(hoop==null||trail.size()<3)return null;
        Point a=trail.get(trail.size()-3),b=trail.get(trail.size()-2),c=trail.get(trail.size()-1);
        double ab=b.t()-a.t(),bc=c.t()-b.t(),span=c.t()-a.t();
        if(ab<=0||bc<=0||ab>.35||bc>.35||span<.12||span>.65)return null;
        double v1=(b.y()-a.y())/ab,v2=(c.y()-b.y())/bc;
        if(!Double.isFinite(v1)||!Double.isFinite(v2))return null;
        if(v1>=-Math.max(12,.5*hoop.height())||v2-v1<Math.max(10,.5*hoop.height()))return null;
        if(a.y()-Math.min(b.y(),c.y())<Math.max(6,.2*hoop.height()))return null;
        // A short close shot may lose detection before its apex. Three real rising points may
        // establish the approach at rim height if their deceleration predicts a nearby apex above
        // the box. This counts an attempt only; it cannot establish a make or release angle.
        double acceleration=(v2-v1)/span,endVelocity=v2+acceleration*bc;
        double untilApex=acceleration>0?-endVelocity/(2*acceleration):-1;
        boolean approachingAbove=c.y()<hoop.y1()+.5*hoop.height()&&endVelocity<0
            &&untilApex>0&&untilApex<=.65
            &&c.y()-endVelocity*endVelocity/(4*acceleration)<hoop.y1();
        if((Math.min(b.y(),c.y())>=hoop.y1()&&!approachingAbove)||a.y()<hoop.y1()-hoop.height())return null;
        double start=Math.abs(a.x()-hoop.x()),end=Math.abs(c.x()-hoop.x());
        // Looking along the shot direction projects x almost vertically. Keep all time/height/
        // curvature gates and accept a narrow aligned flight without requiring horizontal gain.
        boolean aligned=start<=.6*hoop.width()&&end<=.6*hoop.width()
            &&Math.abs(c.x()-a.x())<=.35*hoop.width()&&Math.min(b.y(),c.y())<hoop.y1();
        if(start>4*hoop.width()||end>2*hoop.width()||(!aligned&&end>=start-.15*hoop.width()))return null;
        if(Math.abs(c.x()-b.x())>2*hoop.width()||Math.abs(b.x()-a.x())>2*hoop.width())return null;
        return a;
    }
    public static Evidence fit(List<Point> trail,Detection hoop,int width,int height){
        return assess(trail,hoop,width,height).evidence();
    }
    public static Assessment assess(List<Point> trail,Detection hoop,int width,int height){
        if(hoop==null)return new Assessment(null,"未偵測到可靠籃框");
        if(trail.size()<MIN_POINTS)return new Assessment(null,"球軌跡不足："+trail.size()+" / "+MIN_POINTS+" 點");
        Point last=trail.get(trail.size()-1);
        ArrayList<Point> points=new ArrayList<>();
        for(Point p:trail)if(last.t()-p.t()<=1.2)points.add(p);
        if(points.size()<MIN_POINTS)return new Assessment(null,"球軌跡不足："+points.size()+" / "+MIN_POINTS+" 點");
        Assessment best=null;
        // Remove held-ball / previous-flight prefixes instead of rejecting the entire history.
        for(int start=0;start<=points.size()-MIN_POINTS;start++){
            Assessment attempt=segment(points.subList(start,points.size()),hoop,width,height);
            if(attempt.evidence()!=null)return attempt;
            if(best==null)best=attempt;
        }
        return best;
    }
    private static Assessment reject(String reason){return new Assessment(null,reason);}
    private static Assessment segment(List<Point> points,Detection hoop,int width,int height){
        Point last=points.get(points.size()-1);
        Point first=points.get(0);double span=last.t()-first.t();
        if(span<MIN_SPAN||span>1.2)return reject("球軌跡時間不足：需至少 0.16 秒");
        double[][] normal=new double[3][4];double sx=0,su=0,suu=0,sux=0;
        int rises=0;double minimum=first.y();
        for(int i=0;i<points.size();i++){
            Point p=points.get(i);double u=(p.t()-first.t())/span;double[] v={1,u,u*u};
            if(!Float.isFinite(p.x())||!Float.isFinite(p.y()))return reject("球座標無效");
            if(i>0){Point prev=points.get(i-1);if(p.t()<=prev.t()||p.t()-prev.t()>.45)return reject("球軌跡中斷超過 0.45 秒");if(p.y()<prev.y()-1)rises++;}
            minimum=Math.min(minimum,p.y());
            for(int r=0;r<3;r++){for(int c=0;c<3;c++)normal[r][c]+=v[r]*v[c];normal[r][3]+=v[r]*p.y();}
            sx+=p.x();su+=u;suu+=u*u;sux+=u*p.x();
        }
        if(rises<2||first.y()-minimum<Math.max(7,height*.014))return reject("球尚未有足夠上升軌跡");
        double[] y=solve(normal);if(y==null)return reject("無法擬合球軌跡");
        double den=points.size()*suu-su*su;if(den<1e-8)return reject("球軌跡時間重複");
        double bx=(points.size()*sux-su*sx)/den,ax=(sx-bx*su)/points.size();
        // Significant downward acceleration, upward launch, and an apex above the rim.
        if(y[2]<Math.max(1.5,height*.003)||y[1]>=-height*.025)return reject("球路曲率或上升速度不符拋物線");
        double apex=-y[1]/(2*y[2]);
        if(apex<=0||apex>2.5||y[0]+y[1]*apex+y[2]*apex*apex>=hoop.y1())return reject("球路最高點不足或預估距離過遠");
        // Prevent a rising bounce away from the basket from being counted as a shot.
        double apexX=ax+bx*apex;
        if(Math.abs(apexX-hoop.x())>Math.abs(first.x()-hoop.x())+hoop.width())return reject("球路朝遠離籃框方向");
        double error=0;
        for(Point p:points){double u=(p.t()-first.t())/span;error+=Math.pow(p.x()-(ax+bx*u),2)+Math.pow(p.y()-(y[0]+y[1]*u+y[2]*u*u),2);}
        error=Math.sqrt(error/points.size());
        if(error>Math.max(4,Math.hypot(width,height)*.018))return reject("球路擬合誤差過大／球位置跳動");
        return new Assessment(new Evidence(first.t(),Math.toDegrees(Math.atan2(-y[1],Math.abs(bx))),error),"拋物線證據成立");
    }
    private static double[] solve(double[][] a){
        for(int col=0;col<3;col++){
            int pivot=col;for(int r=col+1;r<3;r++)if(Math.abs(a[r][col])>Math.abs(a[pivot][col]))pivot=r;
            double[] tmp=a[col];a[col]=a[pivot];a[pivot]=tmp;
            if(Math.abs(a[col][col])<1e-8)return null;
            double d=a[col][col];for(int c=col;c<4;c++)a[col][c]/=d;
            for(int r=0;r<3;r++)if(r!=col){d=a[r][col];for(int c=col;c<4;c++)a[r][c]-=d*a[col][c];}
        }
        return new double[]{a[0][3],a[1][3],a[2][3]};
    }
}
