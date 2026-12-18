package com.swishai.mobile;

import java.util.*;
import com.swishai.mobile.AnalysisEngine.*;

/** Keeps stable pre-release foot observations; confirmation/landing positions never replace them. */
public final class CourtShotTracker {
    public record ShotPoint(int shotId,Double x,Double y,String outcome,String reason) {}
    private record Foot(double time,CourtCalibration.Point point,boolean stable) {}
    private final ArrayDeque<Foot> feet=new ArrayDeque<>();
    private final Map<Integer,CourtCalibration.Point> locked=new HashMap<>();
    private double lastSample=-100;
    public void clearTemporal(){feet.clear();lastSample=-100;}
    public void observe(List<List<Joint>> poses,double time,int width,int height,CourtCalibration calibration){
        if(time<=lastSample)return;lastSample=time;feet.removeIf(f->time-f.time()>2);
        if(calibration==null||poses.size()!=1||poses.get(0).size()<33){feet.clear();return;}
        List<Joint> pose=poses.get(0);double x=0,y=0;
        for(int index:new int[]{27,28,29,30,31,32}){
            Joint j=pose.get(index);if(!Float.isFinite(j.confidence())||j.confidence()<.65||!Float.isFinite(j.x())||!Float.isFinite(j.y())||j.x()<0||j.x()>width||j.y()<0||j.y()>height){feet.clear();return;}
            if(index>=29){x+=j.x();y+=j.y();}
        }
        CourtCalibration.Point point=calibration.project(x/4/width,y/4/height);if(point==null){feet.clear();return;}
        Foot previous=feet.peekLast();boolean stable=previous!=null&&time-previous.time()>=.08&&time-previous.time()<=.45
            &&Math.hypot(point.x()-previous.point().x(),point.y()-previous.point().y())<=.15;
        feet.add(new Foot(time,point,stable));
    }
    public List<ShotPoint> points(List<Shot> shots){
        List<ShotPoint> result=new ArrayList<>();
        for(Shot shot:shots){
            CourtCalibration.Point p=locked.get(shot.id);
            if(p==null&&shot.releaseTime!=null){
                Foot best=null;
                for(Foot foot:feet)if(foot.stable()&&foot.time()<=shot.releaseTime&&shot.releaseTime-foot.time()<=.8)best=foot;
                if(best!=null){p=best.point();locked.put(shot.id,p);}
            }
            result.add(new ShotPoint(shot.id,p==null?null:p.x(),p==null?null:p.y(),shot.outcome,p==null?(shot.releaseTime==null?"未確認離手時刻":"出手前腳部不清楚、未穩定或有多人"):"出手前穩定腳部位置估計"));
        }
        return List.copyOf(result);
    }
}
