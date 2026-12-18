package com.swishai.mobile;
import java.util.List;
import com.swishai.mobile.AnalysisEngine.*;

/** Observed descent from above the rim; does not infer a release time or angle. */
public final class DescendingShot {
    public static Point evidence(List<Point> trail,Detection hoop){
        if(hoop==null||trail.size()<3)return null;
        Point a=trail.get(trail.size()-3),b=trail.get(trail.size()-2),c=trail.get(trail.size()-1);
        if(!Float.isFinite(a.y())||!Float.isFinite(b.y())||!Float.isFinite(c.y()))return null;
        if(a.y()>=ShotDebug.entryLine(hoop)||b.y()>=ShotDebug.entryLine(hoop)||b.y()<=a.y()+1||c.y()<=b.y()+1)return null;
        if(b.t()<=a.t()||c.t()<=b.t()||b.t()-a.t()>.65||c.t()-b.t()>.65||c.t()-a.t()<.12)return null;
        if(c.y()-a.y()<Math.max(6,.12*hoop.height()))return null;
        if(Math.abs(c.x()-hoop.x())>3*hoop.width())return null;
        return a;
    }
}
